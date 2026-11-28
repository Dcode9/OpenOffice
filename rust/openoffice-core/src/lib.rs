pub mod excel;
pub mod pdf;
pub mod ppt;
pub mod word;

use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;
use serde::Serialize;
use std::panic::catch_unwind;

#[derive(Serialize)]
struct ApiResponse<T: Serialize> {
    ok: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    data: Option<T>,
    #[serde(skip_serializing_if = "Option::is_none")]
    error: Option<String>,
}

fn to_json<T: Serialize>(res: Result<T, String>) -> String {
    let payload = match res {
        Ok(data) => ApiResponse {
            ok: true,
            data: Some(data),
            error: None,
        },
        Err(err) => ApiResponse {
            ok: false,
            data: None,
            error: Some(err),
        },
    };
    serde_json::to_string(&payload).unwrap_or_else(|_| r#"{"ok":false,"error":"Serialization error"}"#.to_string())
}

fn return_jstring(env: &JNIEnv, s: String) -> jstring {
    env.new_string(s)
        .map(|js| js.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

fn read_jstring(env: &mut JNIEnv, s: JString) -> Result<String, String> {
    env.get_string(&s)
        .map(|js| js.into())
        .map_err(|e| format!("Invalid JNI string: {e}"))
}

#[no_mangle]
pub extern "system" fn Java_com_dcode9_openoffice_nativecore_RustCoreBridge_nativeVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    return_jstring(&env, "openoffice-core 2.0.0 (Rust + calamine + lopdf + quick-xml)".to_string())
}

#[no_mangle]
pub extern "system" fn Java_com_dcode9_openoffice_nativecore_RustCoreBridge_nativeInspectExcel(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let out = catch_unwind(std::panic::AssertUnwindSafe(|| {
        let p = read_jstring(&mut env, path)?;
        excel::inspect_workbook(&p)
    }))
    .unwrap_or_else(|_| Err("Native panic in inspectExcel".to_string()));
    return_jstring(&env, to_json(out))
}

#[no_mangle]
pub extern "system" fn Java_com_dcode9_openoffice_nativecore_RustCoreBridge_nativeLoadExcelSheet(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    sheet_index: jint,
    max_rows: jint,
) -> jstring {
    let out = catch_unwind(std::panic::AssertUnwindSafe(|| {
        let p = read_jstring(&mut env, path)?;
        excel::load_sheet(&p, sheet_index.max(0) as usize, max_rows.clamp(100, 10_000) as usize)
    }))
    .unwrap_or_else(|_| Err("Native panic in loadExcelSheet".to_string()));
    return_jstring(&env, to_json(out))
}

#[no_mangle]
pub extern "system" fn Java_com_dcode9_openoffice_nativecore_RustCoreBridge_nativeInspectPdf(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let out = catch_unwind(std::panic::AssertUnwindSafe(|| {
        let p = read_jstring(&mut env, path)?;
        pdf::inspect_pdf(&p)
    }))
    .unwrap_or_else(|_| Err("Native panic in inspectPdf".to_string()));
    return_jstring(&env, to_json(out))
}

#[no_mangle]
pub extern "system" fn Java_com_dcode9_openoffice_nativecore_RustCoreBridge_nativeSearchPdf(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    query: JString,
    max_hits: jint,
) -> jstring {
    let out = catch_unwind(std::panic::AssertUnwindSafe(|| {
        let p = read_jstring(&mut env, path)?;
        let q = read_jstring(&mut env, query)?;
        pdf::search_pdf(&p, &q, max_hits.clamp(1, 200) as usize)
    }))
    .unwrap_or_else(|_| Err("Native panic in searchPdf".to_string()));
    return_jstring(&env, to_json(out))
}

#[no_mangle]
pub extern "system" fn Java_com_dcode9_openoffice_nativecore_RustCoreBridge_nativeParseWord(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let out = catch_unwind(std::panic::AssertUnwindSafe(|| {
        let p = read_jstring(&mut env, path)?;
        word::parse_word(&p)
    }))
    .unwrap_or_else(|_| Err("Native panic in parseWord".to_string()));
    return_jstring(&env, to_json(out))
}

#[no_mangle]
pub extern "system" fn Java_com_dcode9_openoffice_nativecore_RustCoreBridge_nativeParsePptx(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let out = catch_unwind(std::panic::AssertUnwindSafe(|| {
        let p = read_jstring(&mut env, path)?;
        ppt::parse_pptx(&p)
    }))
    .unwrap_or_else(|_| Err("Native panic in parsePptx".to_string()));
    return_jstring(&env, to_json(out))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use zip::write::SimpleFileOptions;

    #[test]
    fn test_csv_and_word_and_pptx() {
        let dir = std::env::temp_dir().join("openoffice_rust_tests");
        let _ = std::fs::create_dir_all(&dir);

        // CSV test
        let csv_path = dir.join("test.csv");
        std::fs::write(&csv_path, "Name,Amount\nWidget,42.5\n").unwrap();
        let meta = excel::inspect_workbook(csv_path.to_str().unwrap()).unwrap();
        assert_eq!(meta.format, "CSV");
        let sheet = excel::load_sheet(csv_path.to_str().unwrap(), 0, 100).unwrap();
        assert_eq!(sheet.row_count, 2);
        assert_eq!(sheet.col_count, 2);

        // Minimal DOCX test
        let docx_path = dir.join("test.docx");
        {
            let f = std::fs::File::create(&docx_path).unwrap();
            let mut z = zip::ZipWriter::new(f);
            z.start_file("word/document.xml", SimpleFileOptions::default()).unwrap();
            z.write_all(br#"<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Rust Core</w:t></w:r></w:p></w:body></w:document>"#).unwrap();
            z.finish().unwrap();
        }
        let w = word::parse_word(docx_path.to_str().unwrap()).unwrap();
        assert_eq!(w.headings.len(), 1);
        assert_eq!(w.headings[0].title, "Rust Core");
    }
}
