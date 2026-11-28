use calamine::{open_workbook_auto, Data, Reader};
use serde::Serialize;
use std::path::Path;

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
}

#[derive(Serialize)]
pub struct SheetPayload {
    pub name: String,
    pub row_count: u32,
    pub col_count: u32,
    pub col_widths: Vec<u32>,
    pub cells: Vec<CellDto>,
    pub truncated: bool,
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

            if !display.is_empty() || formula_opt.is_some() {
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
                });
            }
        }
    }

    Ok(SheetPayload {
        name: sheet_name,
        row_count: clamped_rows as u32,
        col_count: clamped_cols as u32,
        col_widths,
        cells,
        truncated,
    })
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
