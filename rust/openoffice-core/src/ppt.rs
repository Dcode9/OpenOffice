use base64::Engine as _;
use quick_xml::events::Event;
use quick_xml::Reader;
use serde::Serialize;
use std::collections::HashMap;
use std::fs::File;
use std::io::Read;
use std::path::Path;
use zip::ZipArchive;

#[derive(Serialize)]
pub struct SlideDto {
    pub number: usize,
    pub title: String,
    pub bg_hex: String,
    pub html: String,
    pub notes: Option<String>,
}

#[derive(Serialize)]
pub struct PresentationPayload {
    pub title: String,
    pub width_px: u32,
    pub height_px: u32,
    pub aspect_ratio: f32,
    pub slides: Vec<SlideDto>,
}

/// Theme-aware, slide-master-aware PowerPoint (.pptx) to self-contained HTML5/SVG renderer in Rust.
pub fn parse_pptx(path_str: &str) -> Result<PresentationPayload, String> {
    let path = Path::new(path_str);
    let title = path
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("Presentation.pptx")
        .to_string();

    let file = File::open(path).map_err(|e| format!("Failed to open PPTX: {e}"))?;
    let mut zip = ZipArchive::new(file).map_err(|e| format!("Invalid PPTX archive: {e}"))?;

    let theme_colors = parse_theme_colors(&mut zip);
    let master_bg = parse_master_background(&mut zip, &theme_colors);
    let pres_rels = parse_rels(&mut zip, "ppt/_rels/presentation.xml.rels");
    let (cx, cy, mut slide_paths) = parse_presentation_xml(&mut zip, &pres_rels);

    if slide_paths.is_empty() {
        let mut fallback: Vec<(usize, String)> = Vec::new();
        for i in 0..zip.len() {
            if let Ok(entry) = zip.by_index(i) {
                let name = entry.name().to_string();
                if name.starts_with("ppt/slides/slide") && name.ends_with(".xml") {
                    let num = name
                        .trim_start_matches("ppt/slides/slide")
                        .trim_end_matches(".xml")
                        .parse::<usize>()
                        .unwrap_or(9999);
                    fallback.push((num, name));
                }
            }
        }
        fallback.sort_by_key(|(n, _)| *n);
        slide_paths = fallback.into_iter().map(|(_, p)| p).collect();
    }

    let aspect_ratio = (cx as f32 / cy.max(1) as f32).clamp(1.0, 2.4);
    let width_px: u32 = 1280;
    let height_px: u32 = ((width_px as f32) / aspect_ratio).round() as u32;

    let mut slides = Vec::with_capacity(slide_paths.len());
    for (idx, slide_path) in slide_paths.iter().enumerate() {
        let slide = render_slide(
            &mut zip,
            slide_path,
            idx + 1,
            cx,
            cy,
            width_px,
            height_px,
            &theme_colors,
            master_bg.as_deref(),
        );
        slides.push(slide);
    }

    Ok(PresentationPayload {
        title,
        width_px,
        height_px,
        aspect_ratio,
        slides,
    })
}

fn parse_theme_colors(zip: &mut ZipArchive<File>) -> HashMap<String, String> {
    let mut map = HashMap::new();
    // Sensible Office default theme palette
    map.insert("dk1".into(), "111827".into());
    map.insert("lt1".into(), "FFFFFF".into());
    map.insert("dk2".into(), "1F2937".into());
    map.insert("lt2".into(), "F3F4F6".into());
    map.insert("tx1".into(), "111827".into());
    map.insert("bg1".into(), "FFFFFF".into());
    map.insert("accent1".into(), "059669".into());
    map.insert("accent2".into(), "2563EB".into());

    let mut xml = String::new();
    let Ok(mut entry) = zip.by_name("ppt/theme/theme1.xml") else {
        return map;
    };
    if entry.read_to_string(&mut xml).is_err() {
        return map;
    }

    let mut reader = Reader::from_str(&xml);
    let mut current_slot: Option<String> = None;
    loop {
        match reader.read_event() {
            Ok(Event::Start(ref e)) => {
                let name = String::from_utf8_lossy(local_name(e.name().as_ref())).to_string();
                if matches!(
                    name.as_str(),
                    "dk1" | "lt1" | "dk2" | "lt2" | "accent1" | "accent2" | "accent3" | "accent4" | "accent5" | "accent6" | "hlink"
                ) {
                    current_slot = Some(name);
                } else if let Some(ref slot) = current_slot {
                    if name == "srgbClr" {
                        if let Some(v) = attr_val(e, b"val") {
                            map.insert(slot.clone(), v);
                        }
                    } else if name == "sysClr" {
                        if let Some(v) = attr_val(e, b"lastClr") {
                            map.insert(slot.clone(), v);
                        }
                    }
                }
            }
            Ok(Event::Empty(ref e)) => {
                let name = String::from_utf8_lossy(local_name(e.name().as_ref())).to_string();
                if let Some(ref slot) = current_slot {
                    if name == "srgbClr" {
                        if let Some(v) = attr_val(e, b"val") {
                            map.insert(slot.clone(), v);
                        }
                    } else if name == "sysClr" {
                        if let Some(v) = attr_val(e, b"lastClr") {
                            map.insert(slot.clone(), v);
                        }
                    }
                }
            }
            Ok(Event::End(ref e)) => {
                let name = String::from_utf8_lossy(local_name(e.name().as_ref())).to_string();
                if current_slot.as_deref() == Some(name.as_str()) {
                    current_slot = None;
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }
    if let Some(dk1) = map.get("dk1").cloned() {
        map.insert("tx1".into(), dk1);
    }
    if let Some(lt1) = map.get("lt1").cloned() {
        map.insert("bg1".into(), lt1);
    }
    map
}

fn parse_master_background(zip: &mut ZipArchive<File>, theme: &HashMap<String, String>) -> Option<String> {
    let mut xml = String::new();
    zip.by_name("ppt/slideMasters/slideMaster1.xml")
        .ok()?
        .read_to_string(&mut xml)
        .ok()?;
    extract_bg_color(&xml, theme)
}

fn extract_bg_color(xml: &str, theme: &HashMap<String, String>) -> Option<String> {
    let mut reader = Reader::from_str(xml);
    let mut in_bg = false;
    loop {
        match reader.read_event() {
            Ok(Event::Start(ref e)) => {
                let _qn = e.name(); let local = local_name(_qn.as_ref());
                if local == b"bg" {
                    in_bg = true;
                } else if in_bg {
                    if let Some(hex) = resolve_color_tag(local, e, theme) {
                        return Some(hex);
                    }
                }
            }
            Ok(Event::Empty(ref e)) if in_bg => {
                if let Some(hex) = resolve_color_tag(local_name(e.name().as_ref()), e, theme) {
                    return Some(hex);
                }
            }
            Ok(Event::End(ref e)) if local_name(e.name().as_ref()) == b"bg" => break,
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }
    None
}

fn parse_presentation_xml(zip: &mut ZipArchive<File>, rels: &HashMap<String, String>) -> (i64, i64, Vec<String>) {
    let mut cx: i64 = 12_192_000;
    let mut cy: i64 = 6_858_000;
    let mut paths = Vec::new();
    let mut xml = String::new();
    let Ok(mut entry) = zip.by_name("ppt/presentation.xml") else {
        return (cx, cy, paths);
    };
    if entry.read_to_string(&mut xml).is_err() {
        return (cx, cy, paths);
    }
    let mut reader = Reader::from_str(&xml);
    loop {
        match reader.read_event() {
            Ok(Event::Empty(ref e)) | Ok(Event::Start(ref e)) => {
                let _qn = e.name(); let local = local_name(_qn.as_ref());
                if local == b"sldSz" {
                    if let Some(v) = attr_val(e, b"cx").and_then(|s| s.parse::<i64>().ok()) {
                        cx = v;
                    }
                    if let Some(v) = attr_val(e, b"cy").and_then(|s| s.parse::<i64>().ok()) {
                        cy = v;
                    }
                } else if local == b"sldId" {
                    if let Some(rid) = attr_val(e, b"id") {
                        if let Some(target) = rels.get(&rid) {
                            let clean = target.trim_start_matches('/');
                            let full = if clean.starts_with("ppt/") {
                                clean.to_string()
                            } else {
                                format!("ppt/{clean}")
                            };
                            paths.push(full);
                        }
                    }
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }
    (cx, cy, paths)
}

#[allow(clippy::too_many_arguments)]
fn render_slide(
    zip: &mut ZipArchive<File>,
    slide_path: &str,
    number: usize,
    slide_cx: i64,
    slide_cy: i64,
    width_px: u32,
    height_px: u32,
    theme: &HashMap<String, String>,
    master_bg: Option<&str>,
) -> SlideDto {
    let mut xml = String::new();
    if let Ok(mut entry) = zip.by_name(slide_path) {
        let _ = entry.read_to_string(&mut xml);
    }

    let file_name = slide_path.rsplit('/').next().unwrap_or("slide1.xml");
    let rels = parse_rels(zip, &format!("ppt/slides/_rels/{file_name}.rels"));
    let notes = rels
        .values()
        .find(|t| t.to_ascii_lowercase().contains("notesslide"))
        .and_then(|t| parse_notes(zip, &resolve_rel_path("ppt/slides", t)));

    let bg_hex = extract_bg_color(&xml, theme)
        .or_else(|| master_bg.map(String::from))
        .unwrap_or_else(|| "FFFFFF".to_string());
    let default_ink = if is_dark_hex(&bg_hex) { "F8FAFC" } else { "111827" };

    let mut html_elements = String::new();
    let mut title_preview = String::new();

    let mut reader = Reader::from_str(&xml);
    reader.config_mut().trim_text(false);

    // State machine for shapes, pictures, and tables
    let mut mode: u8 = 0; // 1 = sp, 2 = pic, 3 = graphicFrame/table
    let mut depth: usize = 0;
    let mut mode_depth: usize = 0;

    let mut is_title = false;
    let mut x_emu: i64 = 0;
    let mut y_emu: i64 = 0;
    let mut w_emu: i64 = 0;
    let mut h_emu: i64 = 0;
    let mut shape_fill: Option<String> = None;
    let mut in_sp_pr = false;
    let mut in_solid_fill = false;

    let mut para_html = String::new();
    let mut in_p = false;
    let mut para_lvl: u8 = 0;
    let mut para_align = "left";
    let mut cur_run_text = String::new();
    let mut in_r_pr = false;
    let mut run_bold = false;
    let mut run_italic = false;
    let mut run_size_pt: f32 = 20.0;
    let mut run_color: Option<String> = None;
    let mut in_t = false;
    let mut pic_embed_id: Option<String> = None;

    let mut tbl_rows: Vec<Vec<String>> = Vec::new();
    let mut cur_row: Vec<String> = Vec::new();
    let mut in_tc = false;
    let mut tc_text = String::new();

    loop {
        match reader.read_event() {
            Ok(Event::Start(ref e)) => {
                depth += 1;
                let _qn = e.name(); let local = local_name(_qn.as_ref());
                if mode == 0 {
                    match local {
                        b"sp" => {
                            mode = 1;
                            mode_depth = depth;
                            is_title = false;
                            x_emu = 0;
                            y_emu = 0;
                            w_emu = 0;
                            h_emu = 0;
                            shape_fill = None;
                            para_html.clear();
                        }
                        b"pic" => {
                            mode = 2;
                            mode_depth = depth;
                            x_emu = 0;
                            y_emu = 0;
                            w_emu = 0;
                            h_emu = 0;
                            pic_embed_id = None;
                        }
                        b"graphicFrame" => {
                            mode = 3;
                            mode_depth = depth;
                            x_emu = 0;
                            y_emu = 0;
                            w_emu = 0;
                            h_emu = 0;
                            tbl_rows.clear();
                        }
                        _ => {}
                    }
                } else {
                    match local {
                        b"spPr" => in_sp_pr = true,
                        b"solidFill" => in_solid_fill = true,
                        b"ph" => {
                            if let Some(t) = attr_val(e, b"type") {
                                if t == "title" || t == "ctrTitle" {
                                    is_title = true;
                                }
                            }
                        }
                        b"off" => {
                            x_emu = attr_val(e, b"x").and_then(|s| s.parse().ok()).unwrap_or(x_emu);
                            y_emu = attr_val(e, b"y").and_then(|s| s.parse().ok()).unwrap_or(y_emu);
                        }
                        b"ext" => {
                            w_emu = attr_val(e, b"cx").and_then(|s| s.parse().ok()).unwrap_or(w_emu);
                            h_emu = attr_val(e, b"cy").and_then(|s| s.parse().ok()).unwrap_or(h_emu);
                        }
                        b"blip" if mode == 2 => {
                            pic_embed_id = attr_val(e, b"embed");
                        }
                        b"p" if mode == 1 => {
                            in_p = true;
                            para_lvl = 0;
                            para_align = "left";
                            cur_run_text.clear();
                        }
                        b"pPr" if in_p => {
                            para_lvl = attr_val(e, b"lvl").and_then(|s| s.parse().ok()).unwrap_or(0);
                            if let Some(al) = attr_val(e, b"algn") {
                                para_align = match al.as_str() {
                                    "ctr" => "center",
                                    "r" => "right",
                                    "just" => "justify",
                                    _ => "left",
                                };
                            }
                        }
                        b"rPr" if in_p => {
                            in_r_pr = true;
                            run_bold = attr_val(e, b"b").as_deref() == Some("1") || is_title;
                            run_italic = attr_val(e, b"i").as_deref() == Some("1");
                            run_size_pt = attr_val(e, b"sz")
                                .and_then(|s| s.parse::<f32>().ok())
                                .map(|v| (v / 100.0).clamp(11.0, 64.0))
                                .unwrap_or(if is_title { 38.0 } else { 22.0 });
                            run_color = None;
                        }
                        b"srgbClr" | b"schemeClr" => {
                            if let Some(hex) = resolve_color_tag(local, e, theme) {
                                if in_r_pr && run_color.is_none() {
                                    run_color = Some(hex);
                                } else if in_sp_pr && in_solid_fill && shape_fill.is_none() {
                                    shape_fill = Some(hex);
                                }
                            }
                        }
                        b"t" => in_t = true,
                        b"tr" if mode == 3 => cur_row.clear(),
                        b"tc" if mode == 3 => {
                            in_tc = true;
                            tc_text.clear();
                        }
                        _ => {}
                    }
                }
            }
            Ok(Event::Empty(ref e)) if mode != 0 => {
                let _qn = e.name(); let local = local_name(_qn.as_ref());
                match local {
                    b"ph" => {
                        if let Some(t) = attr_val(e, b"type") {
                            if t == "title" || t == "ctrTitle" {
                                is_title = true;
                            }
                        }
                    }
                    b"off" => {
                        x_emu = attr_val(e, b"x").and_then(|s| s.parse().ok()).unwrap_or(x_emu);
                        y_emu = attr_val(e, b"y").and_then(|s| s.parse().ok()).unwrap_or(y_emu);
                    }
                    b"ext" => {
                        w_emu = attr_val(e, b"cx").and_then(|s| s.parse().ok()).unwrap_or(w_emu);
                        h_emu = attr_val(e, b"cy").and_then(|s| s.parse().ok()).unwrap_or(h_emu);
                    }
                    b"blip" if mode == 2 => {
                        pic_embed_id = attr_val(e, b"embed");
                    }
                    b"pPr" if in_p => {
                        para_lvl = attr_val(e, b"lvl").and_then(|s| s.parse().ok()).unwrap_or(0);
                    }
                    b"rPr" if in_p => {
                        run_bold = attr_val(e, b"b").as_deref() == Some("1") || is_title;
                        run_italic = attr_val(e, b"i").as_deref() == Some("1");
                        run_size_pt = attr_val(e, b"sz")
                            .and_then(|s| s.parse::<f32>().ok())
                            .map(|v| (v / 100.0).clamp(11.0, 64.0))
                            .unwrap_or(if is_title { 38.0 } else { 22.0 });
                    }
                    b"srgbClr" | b"schemeClr" => {
                        if let Some(hex) = resolve_color_tag(local, e, theme) {
                            if in_r_pr && run_color.is_none() {
                                run_color = Some(hex);
                            } else if in_sp_pr && in_solid_fill && shape_fill.is_none() {
                                shape_fill = Some(hex);
                            }
                        }
                    }
                    _ => {}
                }
            }
            Ok(Event::Text(ref e)) if in_t => {
                if let Ok(t) = e.unescape() {
                    let s = t.into_owned();
                    if mode == 3 && in_tc {
                        tc_text.push_str(&s);
                    } else if mode == 1 && in_p {
                        if title_preview.is_empty() && is_title && !s.trim().is_empty() {
                            title_preview = s.trim().to_string();
                        }
                        let col = run_color.as_deref().unwrap_or(default_ink);
                        let fw = if run_bold { "700" } else { "400" };
                        let fs = if run_italic { "italic" } else { "normal" };
                        cur_run_text.push_str(&format!(
                            "<span style=\"color:#{};font-weight:{};font-style:{};font-size:{:.1}px;\">{}</span>",
                            col,
                            fw,
                            fs,
                            run_size_pt * 1.25,
                            escape_html(&s)
                        ));
                    }
                }
            }
            Ok(Event::End(ref e)) => {
                let _qn = e.name(); let local = local_name(_qn.as_ref());
                match local {
                    b"t" => in_t = false,
                    b"rPr" => in_r_pr = false,
                    b"spPr" => in_sp_pr = false,
                    b"solidFill" => in_solid_fill = false,
                    b"p" if mode == 1 && in_p => {
                        in_p = false;
                        if !cur_run_text.is_empty() {
                            let pad = para_lvl as u32 * 24;
                            let bullet = if !is_title && para_lvl > 0 { "• " } else { "" };
                            para_html.push_str(&format!(
                                "<p style=\"margin:0 0 10px 0;padding-left:{}px;text-align:{};line-height:1.3;\">{}{}</p>",
                                pad, para_align, bullet, cur_run_text
                            ));
                        }
                    }
                    b"tc" if mode == 3 && in_tc => {
                        in_tc = false;
                        cur_row.push(tc_text.trim().to_string());
                    }
                    b"tr" if mode == 3 => {
                        if !cur_row.is_empty() {
                            tbl_rows.push(std::mem::take(&mut cur_row));
                        }
                    }
                    _ => {}
                }

                if mode != 0 && depth == mode_depth {
                    let left = (x_emu as f64 / slide_cx.max(1) as f64 * width_px as f64).clamp(0.0, width_px as f64);
                    let top = (y_emu as f64 / slide_cy.max(1) as f64 * height_px as f64).clamp(0.0, height_px as f64);
                    let w = if w_emu > 0 {
                        (w_emu as f64 / slide_cx.max(1) as f64 * width_px as f64).clamp(24.0, width_px as f64)
                    } else {
                        width_px as f64 * 0.88
                    };
                    let h = if h_emu > 0 {
                        (h_emu as f64 / slide_cy.max(1) as f64 * height_px as f64).clamp(24.0, height_px as f64)
                    } else {
                        height_px as f64 * 0.25
                    };

                    if mode == 1 && (!para_html.is_empty() || shape_fill.is_some()) {
                        let bg_css = shape_fill
                            .as_ref()
                            .map(|c| format!("background:#{c};border-radius:12px;padding:12px 16px;"))
                            .unwrap_or_default();
                        html_elements.push_str(&format!(
                            "<div style=\"position:absolute;left:{:.1}px;top:{:.1}px;width:{:.1}px;min-height:{:.1}px;box-sizing:border-box;overflow:hidden;{}\">{}</div>",
                            left, top, w, h, bg_css, para_html
                        ));
                    } else if mode == 2 {
                        if let Some(ref eid) = pic_embed_id {
                            if let Some(target) = rels.get(eid) {
                                let img_path = resolve_rel_path("ppt/slides", target);
                                if let Some(data_uri) = encode_zip_image(zip, &img_path) {
                                    html_elements.push_str(&format!(
                                        "<img src=\"{}\" style=\"position:absolute;left:{:.1}px;top:{:.1}px;width:{:.1}px;height:{:.1}px;object-fit:contain;border-radius:8px;\" />",
                                        data_uri, left, top, w, h
                                    ));
                                }
                            }
                        }
                    } else if mode == 3 && !tbl_rows.is_empty() {
                        let mut table_html = String::from("<table style=\"width:100%;border-collapse:collapse;font-size:18px;\">");
                        for (r_i, row) in tbl_rows.iter().enumerate() {
                            let row_bg = if r_i == 0 { "rgba(5,150,105,0.16)" } else { "transparent" };
                            table_html.push_str(&format!("<tr style=\"background:{row_bg};\">"));
                            for cell in row {
                                table_html.push_str(&format!(
                                    "<td style=\"border:1px solid rgba(128,128,128,0.35);padding:8px 10px;color:#{};\">{}</td>",
                                    default_ink,
                                    escape_html(cell)
                                ));
                            }
                            table_html.push_str("</tr>");
                        }
                        table_html.push_str("</table>");
                        html_elements.push_str(&format!(
                            "<div style=\"position:absolute;left:{:.1}px;top:{:.1}px;width:{:.1}px;overflow:auto;\">{}</div>",
                            left, top, w, table_html
                        ));
                    }
                    mode = 0;
                }
                depth = depth.saturating_sub(1);
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }

    let full_html = format!(
        "<!doctype html><html><head><meta charset=\"utf-8\"/><meta name=\"viewport\" content=\"width=device-width,initial-scale=1.0,maximum-scale=4.0,user-scalable=yes\"/><style>html,body{{margin:0;padding:0;width:100%;height:100%;background:transparent;display:flex;align-items:center;justify-content:center;font-family:-apple-system,Roboto,sans-serif;overflow:hidden;}}#stage{{position:relative;width:{}px;height:{}px;background:#{};transform-origin:center center;overflow:hidden;box-shadow:0 8px 28px rgba(0,0,0,0.18);border-radius:16px;}}</style></head><body><div id=\"stage\">{}</div><script>function fit(){{var s=document.getElementById('stage');var sc=Math.min(window.innerWidth/{},window.innerHeight/{});s.style.transform='scale('+sc+')';}}window.addEventListener('resize',fit);fit();</script></body></html>",
        width_px, height_px, bg_hex, html_elements, width_px, height_px
    );

    SlideDto {
        number,
        title: if title_preview.is_empty() {
            format!("Slide {number}")
        } else {
            title_preview
        },
        bg_hex,
        html: full_html,
        notes,
    }
}

fn parse_notes(zip: &mut ZipArchive<File>, path: &str) -> Option<String> {
    let mut xml = String::new();
    zip.by_name(path).ok()?.read_to_string(&mut xml).ok()?;
    let mut reader = Reader::from_str(&xml);
    let mut out = String::new();
    let mut in_t = false;
    loop {
        match reader.read_event() {
            Ok(Event::Start(ref e)) if local_name(e.name().as_ref()) == b"t" => in_t = true,
            Ok(Event::Text(ref e)) if in_t => {
                if let Ok(t) = e.unescape() {
                    out.push_str(&t);
                    out.push(' ');
                }
            }
            Ok(Event::End(ref e)) => {
                let _qn = e.name(); let l = local_name(_qn.as_ref());
                if l == b"t" {
                    in_t = false;
                } else if l == b"p" {
                    out.push('\n');
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }
    let clean = out.trim().to_string();
    if clean.is_empty() { None } else { Some(clean) }
}

fn encode_zip_image(zip: &mut ZipArchive<File>, path: &str) -> Option<String> {
    let mut entry = zip.by_name(path).ok()?;
    if entry.size() > 6 * 1024 * 1024 {
        return None;
    }
    let mut bytes = Vec::with_capacity(entry.size() as usize);
    entry.read_to_end(&mut bytes).ok()?;
    let ext = path.rsplit('.').next().unwrap_or("png").to_ascii_lowercase();
    let mime = match ext.as_str() {
        "jpg" | "jpeg" => "image/jpeg",
        "webp" => "image/webp",
        "gif" => "image/gif",
        "svg" => "image/svg+xml",
        _ => "image/png",
    };
    let b64 = base64::engine::general_purpose::STANDARD.encode(&bytes);
    Some(format!("data:{mime};base64,{b64}"))
}

fn parse_rels(zip: &mut ZipArchive<File>, path: &str) -> HashMap<String, String> {
    let mut map = HashMap::new();
    let mut xml = String::new();
    let Ok(mut entry) = zip.by_name(path) else {
        return map;
    };
    if entry.read_to_string(&mut xml).is_err() {
        return map;
    }
    let mut reader = Reader::from_str(&xml);
    loop {
        match reader.read_event() {
            Ok(Event::Empty(ref e)) | Ok(Event::Start(ref e)) => {
                if local_name(e.name().as_ref()) == b"Relationship" {
                    if let (Some(id), Some(target)) = (attr_val(e, b"Id"), attr_val(e, b"Target")) {
                        map.insert(id, target);
                    }
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }
    map
}

fn resolve_rel_path(base_dir: &str, target: &str) -> String {
    let mut stack: Vec<&str> = Vec::new();
    for seg in base_dir.split('/').chain(target.split('/')) {
        if seg.is_empty() || seg == "." {
            continue;
        }
        if seg == ".." {
            stack.pop();
        } else {
            stack.push(seg);
        }
    }
    stack.join("/")
}

fn resolve_color_tag(
    local: &[u8],
    e: &quick_xml::events::BytesStart<'_>,
    theme: &HashMap<String, String>,
) -> Option<String> {
    if local == b"srgbClr" {
        return attr_val(e, b"val").filter(|v| v.len() == 6);
    }
    if local == b"schemeClr" {
        if let Some(key) = attr_val(e, b"val") {
            return theme.get(&key).cloned();
        }
    }
    None
}

fn is_dark_hex(hex: &str) -> bool {
    if hex.len() != 6 {
        return false;
    }
    let r = u8::from_str_radix(&hex[0..2], 16).unwrap_or(255) as f32;
    let g = u8::from_str_radix(&hex[2..4], 16).unwrap_or(255) as f32;
    let b = u8::from_str_radix(&hex[4..6], 16).unwrap_or(255) as f32;
    (0.299 * r + 0.587 * g + 0.114 * b) < 130.0
}

fn escape_html(s: &str) -> String {
    s.replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
}

fn local_name(full: &[u8]) -> &[u8] {
    full.rsplit(|&b| b == b':').next().unwrap_or(full)
}

fn attr_val(e: &quick_xml::events::BytesStart<'_>, name: &[u8]) -> Option<String> {
    for a in e.attributes().flatten() {
        if local_name(a.key.as_ref()) == name {
            return String::from_utf8(a.value.to_vec()).ok();
        }
    }
    None
}
