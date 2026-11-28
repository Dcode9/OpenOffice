use lopdf::{Document, Object, ObjectId};
use serde::Serialize;
use std::collections::HashMap;

#[derive(Serialize)]
pub struct PdfOutlineItem {
    pub title: String,
    pub page_index: u32,
    pub level: u32,
}

#[derive(Serialize)]
pub struct PdfMeta {
    pub page_count: u32,
    pub title: Option<String>,
    pub author: Option<String>,
    pub outline: Vec<PdfOutlineItem>,
    pub has_extractable_text: bool,
}

#[derive(Serialize)]
pub struct PdfSearchHit {
    pub page_index: u32,
    pub snippet: String,
}

pub fn inspect_pdf(path: &str) -> Result<PdfMeta, String> {
    let doc = Document::load(path).map_err(|e| format!("Failed to parse PDF metadata: {e}"))?;
    let pages = doc.get_pages();
    let page_count = pages.len() as u32;

    let mut page_id_to_index: HashMap<ObjectId, u32> = HashMap::with_capacity(pages.len());
    for (page_num, obj_id) in &pages {
        if *page_num >= 1 {
            page_id_to_index.insert(*obj_id, page_num - 1);
        }
    }

    let (title, author) = extract_info(&doc);
    let outline = extract_outline(&doc, &page_id_to_index);

    // Quick probe on first 3 pages to see if text layer exists (vs scanned PDF)
    let mut has_text = false;
    for page_num in 1..=page_count.min(3) {
        if let Ok(text) = doc.extract_text(&[page_num]) {
            if text.trim().len() >= 4 {
                has_text = true;
                break;
            }
        }
    }

    Ok(PdfMeta {
        page_count,
        title,
        author,
        outline,
        has_extractable_text: has_text,
    })
}

pub fn search_pdf(path: &str, query: &str, max_hits: usize) -> Result<Vec<PdfSearchHit>, String> {
    let needle = query.trim().to_lowercase();
    if needle.is_empty() {
        return Ok(Vec::new());
    }
    let doc = Document::load(path).map_err(|e| format!("Failed to open PDF for search: {e}"))?;
    let pages = doc.get_pages();
    let mut sorted_nums: Vec<u32> = pages.keys().copied().collect();
    sorted_nums.sort_unstable();

    let mut hits = Vec::new();
    for page_num in sorted_nums {
        if hits.len() >= max_hits {
            break;
        }
        if let Ok(raw_text) = doc.extract_text(&[page_num]) {
            let normalized = raw_text.split_whitespace().collect::<Vec<_>>().join(" ");
            let lower = normalized.to_lowercase();
            if let Some(pos) = lower.find(&needle) {
                let start = lower[..pos]
                    .char_indices()
                    .rev()
                    .nth(36)
                    .map(|(i, _)| i)
                    .unwrap_or(0);
                let end = lower[pos..]
                    .char_indices()
                    .nth(needle.chars().count() + 64)
                    .map(|(i, _)| pos + i)
                    .unwrap_or(normalized.len());
                let snippet = normalized.get(start..end).unwrap_or(&normalized).trim().to_string();
                hits.push(PdfSearchHit {
                    page_index: page_num.saturating_sub(1),
                    snippet,
                });
            }
        }
    }

    Ok(hits)
}

fn extract_info(doc: &Document) -> (Option<String>, Option<String>) {
    let info_id = match doc.trailer.get(b"Info").and_then(Object::as_reference) {
        Ok(id) => id,
        Err(_) => return (None, None),
    };
    let dict = match doc.get_dictionary(info_id) {
        Ok(d) => d,
        Err(_) => return (None, None),
    };
    let title = dict.get(b"Title").ok().and_then(pdf_string_to_utf8);
    let author = dict.get(b"Author").ok().and_then(pdf_string_to_utf8);
    (title, author)
}

fn extract_outline(doc: &Document, page_map: &HashMap<ObjectId, u32>) -> Vec<PdfOutlineItem> {
    let mut items = Vec::new();
    let catalog = match doc.catalog() {
        Ok(c) => c,
        Err(_) => return items,
    };
    let outlines_ref = match catalog.get(b"Outlines").and_then(Object::as_reference) {
        Ok(id) => id,
        Err(_) => return items,
    };
    let outlines_dict = match doc.get_dictionary(outlines_ref) {
        Ok(d) => d,
        Err(_) => return items,
    };
    if let Ok(first_id) = outlines_dict.get(b"First").and_then(Object::as_reference) {
        walk_outline(doc, first_id, 0, page_map, &mut items);
    }
    items
}

fn walk_outline(
    doc: &Document,
    mut current_id: ObjectId,
    level: u32,
    page_map: &HashMap<ObjectId, u32>,
    out: &mut Vec<PdfOutlineItem>,
) {
    let mut guard = 0;
    while guard < 200 && out.len() < 300 {
        guard += 1;
        let dict = match doc.get_dictionary(current_id) {
            Ok(d) => d,
            Err(_) => break,
        };
        if let Some(title) = dict.get(b"Title").ok().and_then(pdf_string_to_utf8) {
            let page_idx = resolve_outline_page(doc, dict, page_map).unwrap_or(0);
            if !title.trim().is_empty() {
                out.push(PdfOutlineItem {
                    title: title.trim().to_string(),
                    page_index: page_idx,
                    level,
                });
            }
        }
        if level < 3 {
            if let Ok(child_id) = dict.get(b"First").and_then(Object::as_reference) {
                walk_outline(doc, child_id, level + 1, page_map, out);
            }
        }
        match dict.get(b"Next").and_then(Object::as_reference) {
            Ok(next_id) => current_id = next_id,
            Err(_) => break,
        }
    }
}

fn resolve_outline_page(
    doc: &Document,
    dict: &lopdf::Dictionary,
    page_map: &HashMap<ObjectId, u32>,
) -> Option<u32> {
    if let Ok(dest) = dict.get(b"Dest") {
        if let Some(p) = dest_object_to_page(dest, page_map) {
            return Some(p);
        }
    }
    if let Ok(action_obj) = dict.get(b"A") {
        let action_dict = match action_obj {
            Object::Reference(id) => doc.get_dictionary(*id).ok(),
            Object::Dictionary(d) => Some(d),
            _ => None,
        };
        if let Some(ad) = action_dict {
            if let Ok(d) = ad.get(b"D") {
                return dest_object_to_page(d, page_map);
            }
        }
    }
    None
}

fn dest_object_to_page(obj: &Object, page_map: &HashMap<ObjectId, u32>) -> Option<u32> {
    if let Object::Array(arr) = obj {
        if let Some(Object::Reference(page_id)) = arr.first() {
            return page_map.get(page_id).copied();
        }
    }
    None
}

fn pdf_string_to_utf8(obj: &Object) -> Option<String> {
    match obj {
        Object::String(bytes, _) => {
            if bytes.len() >= 2 && bytes[0] == 0xFE && bytes[1] == 0xFF {
                let u16s: Vec<u16> = bytes[2..]
                    .chunks_exact(2)
                    .map(|c| u16::from_be_bytes([c[0], c[1]]))
                    .collect();
                Some(String::from_utf16_lossy(&u16s))
            } else {
                Some(String::from_utf8_lossy(bytes).to_string())
            }
        }
        _ => None,
    }
}
