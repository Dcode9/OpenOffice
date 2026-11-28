use calamine::{open_workbook_auto, Data, Reader};
use quick_xml::events::Event;
use quick_xml::Reader as XmlReader;
use serde::Serialize;
use std::collections::HashMap;
use std::fs::File;
use std::io::Read;
use std::path::Path;
use zip::ZipArchive;

#[derive(Serialize)]
pub struct WorkbookMeta {
    pub sheet_names: Vec<String>,
    pub format: String,
}

#[derive(Serialize)]
pub struct CellDto {
    pub r: u32,
    pub c: u32,
    pub v: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub f: Option<String>,
    pub num: bool,
    #[serde(skip_serializing_if = "is_false")]
    pub b: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub bg: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub fg: Option<String>,
}

fn is_false(v: &bool) -> bool {
    !*v
}

#[derive(Serialize)]
pub struct MergeSpanDto {
    pub r1: u32,
    pub c1: u32,
    pub r2: u32,
    pub c2: u32,
}

#[derive(Serialize)]
pub struct SheetPayload {
    pub name: String,
    pub row_count: u32,
    pub col_count: u32,
    pub col_widths: Vec<u32>,
    pub cells: Vec<CellDto>,
    pub merges: Vec<MergeSpanDto>,
    pub truncated: bool,
}

#[derive(Clone, Default)]
struct XfStyle {
    bold: bool,
    bg_hex: Option<String>,
    fg_hex: Option<String>,
}

fn is_delimited(path: &Path) -> Option<u8> {
    let ext = path.extension()?.to_str()?.to_ascii_lowercase();
    match ext.as_str() {
        "csv" => Some(b','),
        "tsv" => Some(b'\t'),
        _ => None,
    }
}

pub fn inspect_workbook(path_str: &str) -> Result<WorkbookMeta, String> {
    let path = Path::new(path_str);
    if let Some(delim) = is_delimited(path) {
        let name = path
            .file_stem()
            .and_then(|s| s.to_str())
            .unwrap_or("Sheet1")
            .to_string();
        return Ok(WorkbookMeta {
            sheet_names: vec![name],
            format: if delim == b'\t' { "TSV" } else { "CSV" }.to_string(),
        });
    }

    let workbook = open_workbook_auto(path).map_err(|e| format!("Failed to open spreadsheet: {e}"))?;
    let sheet_names = workbook.sheet_names().to_vec();
    let ext = path
        .extension()
        .and_then(|s| s.to_str())
        .unwrap_or("XLSX")
        .to_ascii_uppercase();

    Ok(WorkbookMeta {
        sheet_names: if sheet_names.is_empty() {
            vec!["Sheet1".to_string()]
        } else {
            sheet_names
        },
        format: ext,
    })
}

pub fn load_sheet(path_str: &str, sheet_index: usize, max_rows: usize) -> Result<SheetPayload, String> {
    let path = Path::new(path_str);
    if let Some(delim) = is_delimited(path) {
        return load_delimited(path, delim, max_rows);
    }

    let mut workbook = open_workbook_auto(path).map_err(|e| format!("Failed to open spreadsheet: {e}"))?;
    let sheet_names = workbook.sheet_names().to_vec();
    let sheet_name = sheet_names
        .get(sheet_index)
        .cloned()
        .ok_or_else(|| format!("Sheet index {sheet_index} out of bounds"))?;

    let range = workbook
        .worksheet_range(&sheet_name)
        .map_err(|e| format!("Failed to read sheet '{sheet_name}': {e}"))?;

    let formulas = workbook.worksheet_formula(&sheet_name).ok();
    let (cell_styles, merges) = extract_xlsx_styles_and_merges(path, sheet_index);

    let (start_r, start_c) = range.start().unwrap_or((0, 0));
    let (height, width) = range.get_size();
    let clamped_rows = height.min(max_rows);
    let clamped_cols = width.min(128);
    let truncated = height > max_rows;

    let mut col_widths = vec![8u32; clamped_cols];
    let mut cells = Vec::with_capacity((clamped_rows * clamped_cols).min(4096));

    for r_off in 0..clamped_rows {
        for c_off in 0..clamped_cols {
            let abs_r = start_r + r_off as u32;
            let abs_c = start_c + c_off as u32;
            let val_opt = range.get((r_off, c_off));
            let formula_opt = formulas
                .as_ref()
                .and_then(|f| f.get_value((abs_r, abs_c)))
                .filter(|s| !s.is_empty())
                .cloned();

            let (display, is_num) = match val_opt {
                Some(Data::Empty) | None => (String::new(), false),
                Some(Data::String(s)) => (s.clone(), false),
                Some(Data::Int(i)) => (i.to_string(), true),
                Some(Data::Float(f)) => (format_float(*f), true),
                Some(Data::Bool(b)) => (if *b { "TRUE" } else { "FALSE" }.to_string(), false),
                Some(Data::DateTime(dt)) => {
                    if let Some(naive) = dt.as_datetime() {
                        (naive.date().to_string(), false)
                    } else {
                        (format_float(dt.as_f64()), true)
                    }
                }
                Some(Data::DateTimeIso(s)) => (s.clone(), false),
                Some(Data::DurationIso(s)) => (s.clone(), false),
                Some(Data::Error(e)) => (format!("{e:?}"), false),
            };

            let style = cell_styles.get(&(abs_r, abs_c));
            let has_style = style.is_some_and(|st| st.bg_hex.is_some() || st.bold);

            if !display.is_empty() || formula_opt.is_some() || has_style {
                let len = display.chars().count().clamp(6, 28) as u32;
                if len > col_widths[c_off] {
                    col_widths[c_off] = len;
                }
                cells.push(CellDto {
                    r: r_off as u32,
                    c: c_off as u32,
                    v: display,
                    f: formula_opt,
                    num: is_num,
                    b: style.is_some_and(|st| st.bold),
                    bg: style.and_then(|st| st.bg_hex.clone()),
                    fg: style.and_then(|st| st.fg_hex.clone()),
                });
            }
        }
    }

    // Offset merges relative to range.start()
    let adjusted_merges = merges
        .into_iter()
        .filter_map(|m| {
            if m.r2 < start_r || m.c2 < start_c {
                return None;
            }
            Some(MergeSpanDto {
                r1: m.r1.saturating_sub(start_r),
                c1: m.c1.saturating_sub(start_c),
                r2: m.r2.saturating_sub(start_r).min(clamped_rows.saturating_sub(1) as u32),
                c2: m.c2.saturating_sub(start_c).min(clamped_cols.saturating_sub(1) as u32),
            })
        })
        .collect();

    Ok(SheetPayload {
        name: sheet_name,
        row_count: clamped_rows as u32,
        col_count: clamped_cols as u32,
        col_widths,
        cells,
        merges: adjusted_merges,
        truncated,
    })
}

fn extract_xlsx_styles_and_merges(
    path: &Path,
    sheet_index: usize,
) -> (HashMap<(u32, u32), XfStyle>, Vec<MergeSpanDto>) {
    let Ok(file) = File::open(path) else {
        return (HashMap::new(), Vec::new());
    };
    let Ok(mut zip) = ZipArchive::new(file) else {
        return (HashMap::new(), Vec::new());
    };

    let xfs = parse_styles_xml(&mut zip);
    let sheet_path = format!("xl/worksheets/sheet{}.xml", sheet_index + 1);
    let mut xml = String::new();
    if zip
        .by_name(&sheet_path)
        .ok()
        .and_then(|mut e| e.read_to_string(&mut xml).ok())
        .is_none()
    {
        return (HashMap::new(), Vec::new());
    }

    let mut style_map = HashMap::new();
    let mut merges = Vec::new();
    let mut reader = XmlReader::from_str(&xml);

    loop {
        match reader.read_event() {
            Ok(Event::Start(ref e)) | Ok(Event::Empty(ref e)) => {
                let _qn = e.name();
                let local = local_name(_qn.as_ref());
                if local == b"c" {
                    if let (Some(addr), Some(s_idx)) = (
                        attr_val(e, b"r"),
                        attr_val(e, b"s").and_then(|s| s.parse::<usize>().ok()),
                    ) {
                        if let Some(xf) = xfs.get(s_idx) {
                            if xf.bold || xf.bg_hex.is_some() || xf.fg_hex.is_some() {
                                if let Some((r, c)) = parse_cell_ref(&addr) {
                                    style_map.insert((r, c), xf.clone());
                                }
                            }
                        }
                    }
                } else if local == b"mergeCell" {
                    if let Some(ref_str) = attr_val(e, b"ref") {
                        let mut parts = ref_str.split(':');
                        if let (Some(a), Some(b)) = (parts.next(), parts.next()) {
                            if let (Some((r1, c1)), Some((r2, c2))) = (parse_cell_ref(a), parse_cell_ref(b)) {
                                merges.push(MergeSpanDto { r1, c1, r2, c2 });
                            }
                        }
                    }
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }

    (style_map, merges)
}

fn parse_styles_xml(zip: &mut ZipArchive<File>) -> Vec<XfStyle> {
    let mut xml = String::new();
    let Ok(mut entry) = zip.by_name("xl/styles.xml") else {
        return Vec::new();
    };
    if entry.read_to_string(&mut xml).is_err() {
        return Vec::new();
    }

    let mut fonts: Vec<(bool, Option<String>)> = Vec::new();
    let mut fills: Vec<Option<String>> = Vec::new();
    let mut xfs: Vec<XfStyle> = Vec::new();

    let mut section: u8 = 0; // 1=fonts, 2=fills, 3=cellXfs
    let mut cur_bold = false;
    let mut cur_fg: Option<String> = None;
    let mut cur_bg: Option<String> = None;
    let mut in_font = false;
    let mut in_fill = false;

    let mut reader = XmlReader::from_str(&xml);
    loop {
        match reader.read_event() {
            Ok(Event::Start(ref e)) => {
                let _qn = e.name();
                let local = local_name(_qn.as_ref());
                match local {
                    b"fonts" => section = 1,
                    b"fills" => section = 2,
                    b"cellXfs" => section = 3,
                    b"font" if section == 1 => {
                        in_font = true;
                        cur_bold = false;
                        cur_fg = None;
                    }
                    b"fill" if section == 2 => {
                        in_fill = true;
                        cur_bg = None;
                    }
                    b"b" if in_font => cur_bold = true,
                    b"color" if in_font => {
                        if let Some(rgb) = attr_val(e, b"rgb") {
                            cur_fg = normalize_argb(&rgb);
                        }
                    }
                    b"fgColor" if in_fill => {
                        if let Some(rgb) = attr_val(e, b"rgb") {
                            cur_bg = normalize_argb(&rgb);
                        }
                    }
                    b"xf" if section == 3 => {
                        xfs.push(resolve_xf(e, &fonts, &fills));
                    }
                    _ => {}
                }
            }
            Ok(Event::Empty(ref e)) => {
                let _qn = e.name();
                let local = local_name(_qn.as_ref());
                match local {
                    b"b" if in_font => cur_bold = true,
                    b"color" if in_font => {
                        if let Some(rgb) = attr_val(e, b"rgb") {
                            cur_fg = normalize_argb(&rgb);
                        }
                    }
                    b"fgColor" if in_fill => {
                        if let Some(rgb) = attr_val(e, b"rgb") {
                            cur_bg = normalize_argb(&rgb);
                        }
                    }
                    b"xf" if section == 3 => {
                        xfs.push(resolve_xf(e, &fonts, &fills));
                    }
                    _ => {}
                }
            }
            Ok(Event::End(ref e)) => {
                let _qn = e.name();
                let local = local_name(_qn.as_ref());
                match local {
                    b"font" if in_font => {
                        in_font = false;
                        fonts.push((cur_bold, cur_fg.take()));
                    }
                    b"fill" if in_fill => {
                        in_fill = false;
                        fills.push(cur_bg.take());
                    }
                    b"fonts" | b"fills" | b"cellXfs" => section = 0,
                    _ => {}
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }
    xfs
}

fn resolve_xf(
    e: &quick_xml::events::BytesStart<'_>,
    fonts: &[(bool, Option<String>)],
    fills: &[Option<String>],
) -> XfStyle {
    let font_id = attr_val(e, b"fontId").and_then(|s| s.parse::<usize>().ok());
    let fill_id = attr_val(e, b"fillId").and_then(|s| s.parse::<usize>().ok());
    let (bold, fg_hex) = font_id
        .and_then(|id| fonts.get(id))
        .cloned()
        .unwrap_or((false, None));
    // Fill IDs 0 and 1 in OOXML are built-in "none" and "gray125"
    let bg_hex = fill_id
        .filter(|&id| id >= 2)
        .and_then(|id| fills.get(id))
        .cloned()
        .flatten();
    XfStyle { bold, bg_hex, fg_hex }
}

fn normalize_argb(raw: &str) -> Option<String> {
    let clean = raw.trim();
    if clean.len() == 8 {
        if clean.starts_with("00") {
            return None; // transparent
        }
        Some(clean[2..8].to_string())
    } else if clean.len() == 6 {
        Some(clean.to_string())
    } else {
        None
    }
}

fn parse_cell_ref(s: &str) -> Option<(u32, u32)> {
    let mut col: u32 = 0;
    let mut idx = 0;
    let bytes = s.as_bytes();
    while idx < bytes.len() && bytes[idx].is_ascii_alphabetic() {
        let ch = bytes[idx].to_ascii_uppercase();
        col = col * 26 + (ch - b'A' + 1) as u32;
        idx += 1;
    }
    if col == 0 || idx >= bytes.len() {
        return None;
    }
    let row = s[idx..].parse::<u32>().ok()?.checked_sub(1)?;
    Some((row, col - 1))
}

fn load_delimited(path: &Path, delim: u8, max_rows: usize) -> Result<SheetPayload, String> {
    let mut rdr = csv::ReaderBuilder::new()
        .has_headers(false)
        .flexible(true)
        .delimiter(delim)
        .from_path(path)
        .map_err(|e| format!("Failed to read CSV/TSV: {e}"))?;

    let mut cells = Vec::new();
    let mut col_widths: Vec<u32> = Vec::new();
    let mut row_idx: usize = 0;
    let mut max_col: usize = 0;
    let mut truncated = false;

    for record_res in rdr.records() {
        if row_idx >= max_rows {
            truncated = true;
            break;
        }
        let record = match record_res {
            Ok(r) => r,
            Err(_) => continue,
        };
        if record.len() > max_col {
            max_col = record.len().min(128);
            col_widths.resize(max_col, 8);
        }
        for (c_idx, raw) in record.iter().take(128).enumerate() {
            let trimmed = raw.trim();
            if !trimmed.is_empty() {
                let is_num = trimmed.replace(',', "").parse::<f64>().is_ok();
                let len = trimmed.chars().count().clamp(6, 28) as u32;
                if len > col_widths[c_idx] {
                    col_widths[c_idx] = len;
                }
                cells.push(CellDto {
                    r: row_idx as u32,
                    c: c_idx as u32,
                    v: trimmed.to_string(),
                    f: None,
                    num: is_num,
                    b: row_idx == 0,
                    bg: None,
                    fg: None,
                });
            }
        }
        row_idx += 1;
    }

    let name = path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("Sheet1")
        .to_string();

    Ok(SheetPayload {
        name,
        row_count: row_idx as u32,
        col_count: max_col as u32,
        col_widths,
        cells,
        merges: Vec::new(),
        truncated,
    })
}

fn format_float(v: f64) -> String {
    if v.fract() == 0.0 && v.abs() < 1e13 {
        format!("{:.0}", v)
    } else {
        let s = format!("{:.4}", v);
        s.trim_end_matches('0').trim_end_matches('.').to_string()
    }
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
