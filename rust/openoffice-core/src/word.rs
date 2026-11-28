use quick_xml::events::Event;
use quick_xml::Reader;
use serde::Serialize;
use std::fs::{self, File};
use std::io::Read;
use std::path::Path;
use zip::ZipArchive;

#[derive(Serialize)]
pub struct WordRunDto {
    pub text: String,
    pub bold: bool,
    pub italic: bool,
    pub underline: bool,
    pub strike: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub color: Option<String>,
}

#[derive(Serialize)]
#[serde(tag = "kind")]
pub enum WordBlockDto {
    #[serde(rename = "p")]
    Paragraph {
        runs: Vec<WordRunDto>,
        heading: u8,
        align: String,
        bullet: bool,
        indent: u8,
    },
    #[serde(rename = "tbl")]
    Table { rows: Vec<Vec<String>> },
}

#[derive(Serialize)]
pub struct WordHeadingDto {
    pub block_index: usize,
    pub level: u8,
    pub title: String,
}

#[derive(Serialize)]
pub struct ParsedWordPayload {
    pub title: String,
    pub author: Option<String>,
    pub word_count: usize,
    pub headings: Vec<WordHeadingDto>,
    pub blocks: Vec<WordBlockDto>,
}

pub fn parse_word(path_str: &str) -> Result<ParsedWordPayload, String> {
    let path = Path::new(path_str);
    let display_name = path
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("Document")
        .to_string();
    let ext = path
        .extension()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();

    if ext == "txt" {
        let raw = fs::read_to_string(path).map_err(|e| format!("Failed to read text file: {e}"))?;
        let blocks: Vec<WordBlockDto> = raw
            .lines()
            .map(|l| WordBlockDto::Paragraph {
                runs: vec![WordRunDto {
                    text: l.to_string(),
                    bold: false,
                    italic: false,
                    underline: false,
                    strike: false,
                    color: None,
                }],
                heading: 0,
                align: "start".to_string(),
                bullet: false,
                indent: 0,
            })
            .collect();
        let word_count = raw.split_whitespace().count();
        return Ok(ParsedWordPayload {
            title: display_name,
            author: None,
            word_count,
            headings: Vec::new(),
            blocks,
        });
    }

    if ext == "rtf" {
        let raw = fs::read_to_string(path).unwrap_or_default();
        let mut cleaned = String::with_capacity(raw.len() / 2);
        let mut chars = raw.chars().peekable();
        while let Some(c) = chars.next() {
            match c {
                '{' | '}' => {}
                '\\' => {
                    let mut cmd = String::new();
                    while let Some(&n) = chars.peek() {
                        if n.is_ascii_alphanumeric() || n == '-' {
                            cmd.push(n);
                            chars.next();
                        } else {
                            if n == ' ' {
                                chars.next();
                            }
                            break;
                        }
                    }
                    if cmd == "par" || cmd == "line" {
                        cleaned.push('\n');
                    }
                }
                _ => cleaned.push(c),
            }
        }
        let blocks: Vec<WordBlockDto> = cleaned
            .lines()
            .map(|l| l.trim())
            .filter(|l| !l.is_empty())
            .map(|l| WordBlockDto::Paragraph {
                runs: vec![WordRunDto {
                    text: l.to_string(),
                    bold: false,
                    italic: false,
                    underline: false,
                    strike: false,
                    color: None,
                }],
                heading: 0,
                align: "start".to_string(),
                bullet: false,
                indent: 0,
            })
            .collect();
        let word_count = cleaned.split_whitespace().count();
        return Ok(ParsedWordPayload {
            title: display_name,
            author: None,
            word_count,
            headings: Vec::new(),
            blocks,
        });
    }

    parse_docx(path, display_name)
}

fn parse_docx(path: &Path, display_name: String) -> Result<ParsedWordPayload, String> {
    let file = File::open(path).map_err(|e| format!("Failed to open DOCX: {e}"))?;
    let mut zip = ZipArchive::new(file).map_err(|e| format!("Invalid DOCX archive: {e}"))?;

    let (core_title, author) = parse_core_props(&mut zip);

    let mut xml = String::new();
    zip.by_name("word/document.xml")
        .map_err(|_| "Missing word/document.xml".to_string())?
        .read_to_string(&mut xml)
        .map_err(|e| format!("Failed reading document.xml: {e}"))?;

    let mut reader = Reader::from_str(&xml);
    reader.config_mut().trim_text(false);

    let mut blocks: Vec<WordBlockDto> = Vec::new();
    let mut headings: Vec<WordHeadingDto> = Vec::new();
    let mut word_count: usize = 0;

    let mut in_tbl = false;
    let mut tbl_rows: Vec<Vec<String>> = Vec::new();
    let mut cur_row: Vec<String> = Vec::new();
    let mut in_tc = false;
    let mut tc_text = String::new();

    let mut in_p = false;
    let mut runs: Vec<WordRunDto> = Vec::new();
    let mut heading: u8 = 0;
    let mut align = String::from("start");
    let mut bullet = false;
    let mut indent: u8 = 0;

    let mut in_r = false;
    let mut bold = false;
    let mut italic = false;
    let mut underline = false;
    let mut strike = false;
    let mut color: Option<String> = None;
    let mut in_t = false;

    loop {
        match reader.read_event() {
            Ok(Event::Start(ref e)) => {
                let _qn = e.name(); let local = local_name(_qn.as_ref());
                match local {
                    b"tbl" => {
                        in_tbl = true;
                        tbl_rows.clear();
                    }
                    b"tr" if in_tbl => cur_row.clear(),
                    b"tc" if in_tbl => {
                        in_tc = true;
                        tc_text.clear();
                    }
                    b"p" if !in_tbl => {
                        in_p = true;
                        runs.clear();
                        heading = 0;
                        align = String::from("start");
                        bullet = false;
                        indent = 0;
                    }
                    b"numPr" if in_p => bullet = true,
                    b"r" if in_p => {
                        in_r = true;
                        bold = false;
                        italic = false;
                        underline = false;
                        strike = false;
                        color = None;
                    }
                    b"t" => in_t = true,
                    _ => apply_style_tag(local, e, in_p, in_r, &mut heading, &mut align, &mut bullet, &mut indent, &mut bold, &mut italic, &mut underline, &mut strike, &mut color),
                }
            }
            Ok(Event::Empty(ref e)) => {
                let _qn = e.name(); let local = local_name(_qn.as_ref());
                if local == b"br" && in_p && in_r {
                    runs.push(WordRunDto {
                        text: "\n".to_string(),
                        bold,
                        italic,
                        underline,
                        strike,
                        color: color.clone(),
                    });
                } else if local == b"tab" && in_p && in_r {
                    runs.push(WordRunDto {
                        text: "    ".to_string(),
                        bold,
                        italic,
                        underline,
                        strike,
                        color: color.clone(),
                    });
                } else {
                    apply_style_tag(local, e, in_p, in_r, &mut heading, &mut align, &mut bullet, &mut indent, &mut bold, &mut italic, &mut underline, &mut strike, &mut color);
                }
            }
            Ok(Event::Text(ref e)) => {
                if in_t {
                    if let Ok(txt) = e.unescape() {
                        let s = txt.into_owned();
                        if in_tc {
                            tc_text.push_str(&s);
                        } else if in_p && in_r && !s.is_empty() {
                            runs.push(WordRunDto {
                                text: s,
                                bold,
                                italic,
                                underline,
                                strike,
                                color: color.clone(),
                            });
                        }
                    }
                }
            }
            Ok(Event::End(ref e)) => {
                let _qn = e.name(); let local = local_name(_qn.as_ref());
                match local {
                    b"t" => in_t = false,
                    b"r" => in_r = false,
                    b"p" if in_tc => {
                        if !tc_text.is_empty() && !tc_text.ends_with('\n') {
                            tc_text.push('\n');
                        }
                    }
                    b"p" if in_p => {
                        in_p = false;
                        if !runs.is_empty() {
                            let plain: String = runs.iter().map(|r| r.text.as_str()).collect();
                            word_count += plain.split_whitespace().count();
                            let idx = blocks.len();
                            if heading > 0 && !plain.trim().is_empty() {
                                headings.push(WordHeadingDto {
                                    block_index: idx,
                                    level: heading,
                                    title: plain.trim().to_string(),
                                });
                            }
                            blocks.push(WordBlockDto::Paragraph {
                                runs: std::mem::take(&mut runs),
                                heading,
                                align: std::mem::take(&mut align),
                                bullet,
                                indent,
                            });
                        }
                    }
                    b"tc" if in_tc => {
                        in_tc = false;
                        let cell = tc_text.trim().to_string();
                        word_count += cell.split_whitespace().count();
                        cur_row.push(cell);
                    }
                    b"tr" if in_tbl => {
                        if !cur_row.is_empty() {
                            tbl_rows.push(std::mem::take(&mut cur_row));
                        }
                    }
                    b"tbl" if in_tbl => {
                        in_tbl = false;
                        if !tbl_rows.is_empty() {
                            blocks.push(WordBlockDto::Table {
                                rows: std::mem::take(&mut tbl_rows),
                            });
                        }
                    }
                    _ => {}
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }

    Ok(ParsedWordPayload {
        title: core_title.unwrap_or(display_name),
        author,
        word_count,
        headings,
        blocks,
    })
}

#[allow(clippy::too_many_arguments)]
fn apply_style_tag(
    local: &[u8],
    e: &quick_xml::events::BytesStart<'_>,
    in_p: bool,
    in_r: bool,
    heading: &mut u8,
    align: &mut String,
    bullet: &mut bool,
    indent: &mut u8,
    bold: &mut bool,
    italic: &mut bool,
    underline: &mut bool,
    strike: &mut bool,
    color: &mut Option<String>,
) {
    match local {
        b"pStyle" if in_p => {
            if let Some(val) = attr_val(e, b"val") {
                let lower = val.to_ascii_lowercase();
                if lower == "title" {
                    *heading = 1;
                } else if lower == "subtitle" {
                    *heading = 2;
                } else if let Some(rest) = lower.strip_prefix("heading") {
                    if let Ok(lvl) = rest.trim().parse::<u8>() {
                        *heading = lvl.clamp(1, 6);
                    }
                }
                if lower.contains("list") {
                    *bullet = true;
                }
            }
        }
        b"jc" if in_p => {
            if let Some(val) = attr_val(e, b"val") {
                *align = match val.to_ascii_lowercase().as_str() {
                    "center" => "center",
                    "right" | "end" => "end",
                    "both" | "distribute" => "justify",
                    _ => "start",
                }
                .to_string();
            }
        }
        b"ilvl" if in_p => {
            if let Some(val) = attr_val(e, b"val") {
                *indent = val.parse::<u8>().unwrap_or(0).min(4);
            }
        }
        b"b" if in_r => {
            let v = attr_val(e, b"val");
            if v.as_deref() != Some("0") && v.as_deref() != Some("false") {
                *bold = true;
            }
        }
        b"i" if in_r => {
            let v = attr_val(e, b"val");
            if v.as_deref() != Some("0") && v.as_deref() != Some("false") {
                *italic = true;
            }
        }
        b"u" if in_r => {
            if attr_val(e, b"val").as_deref() != Some("none") {
                *underline = true;
            }
        }
        b"strike" | b"dstrike" if in_r => {
            if attr_val(e, b"val").as_deref() != Some("0") {
                *strike = true;
            }
        }
        b"color" if in_r => {
            if let Some(v) = attr_val(e, b"val") {
                if v.len() == 6 && !v.eq_ignore_ascii_case("auto") {
                    *color = Some(v);
                }
            }
        }
        _ => {}
    }
}

fn parse_core_props(zip: &mut ZipArchive<File>) -> (Option<String>, Option<String>) {
    let mut xml = String::new();
    let Ok(mut entry) = zip.by_name("docProps/core.xml") else {
        return (None, None);
    };
    if entry.read_to_string(&mut xml).is_err() {
        return (None, None);
    }
    let mut reader = Reader::from_str(&xml);
    let mut title = None;
    let mut author = None;
    let mut active = 0u8;
    loop {
        match reader.read_event() {
            Ok(Event::Start(ref e)) => {
                active = match local_name(e.name().as_ref()) {
                    b"title" => 1,
                    b"creator" => 2,
                    _ => 0,
                };
            }
            Ok(Event::Text(ref e)) => {
                if let Ok(t) = e.unescape() {
                    let s = t.trim().to_string();
                    if !s.is_empty() {
                        if active == 1 {
                            title = Some(s);
                        } else if active == 2 {
                            author = Some(s);
                        }
                    }
                }
            }
            Ok(Event::End(_)) => active = 0,
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }
    (title, author)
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
