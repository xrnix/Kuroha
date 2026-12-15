use std::collections::HashMap;
use std::sync::{Arc, OnceLock, RwLock};

use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;
use kuroha_sources::error::SourceError;
use kuroha_sources::model::{SearchFilters, SourceConfig};
use kuroha_sources::{ConfiguredSource, MangaSource, SourceRegistry};
use serde::Serialize;
use tokio::runtime::Runtime;

static RUNTIME: OnceLock<Runtime> = OnceLock::new();
static REGISTRY: OnceLock<RwLock<Option<Arc<SourceRegistry>>>> = OnceLock::new();

fn runtime() -> &'static Runtime {
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(4)
            .enable_all()
            .build()
            .expect("failed to create tokio runtime")
    })
}

fn registry_slot() -> &'static RwLock<Option<Arc<SourceRegistry>>> {
    REGISTRY.get_or_init(|| RwLock::new(None))
}

fn current_registry() -> Result<Arc<SourceRegistry>, String> {
    let guard = registry_slot()
        .read()
        .map_err(|_| "registry lock poisoned".to_string())?;
    guard
        .as_ref()
        .cloned()
        .ok_or_else(|| "rust catalog not initialized".to_string())
}

fn get_source(source_id: &str) -> Result<ConfiguredSource, String> {
    let reg = current_registry()?;
    reg.instantiate(source_id)
        .ok_or_else(|| format!("unknown rust source: {source_id}"))
}

#[derive(Serialize)]
struct OkEnvelope<T: Serialize> {
    ok: bool,
    data: T,
}

#[derive(Serialize)]
struct ErrEnvelope {
    ok: bool,
    error: String,
    category: String,
    url: Option<String>,
}

fn ok_json<T: Serialize>(data: T) -> String {
    serde_json::to_string(&OkEnvelope { ok: true, data })
        .unwrap_or_else(|e| err_str("config_error", format!("serialize error: {e}"), None))
}

fn err_str(category: &str, msg: String, url: Option<String>) -> String {
    serde_json::to_string(&ErrEnvelope {
        ok: false,
        error: msg,
        category: category.to_string(),
        url,
    })
    .unwrap_or_else(|_| r#"{"ok":false,"error":"internal serialization failure","category":"config_error"}"#.to_string())
}

fn source_err_json(err: SourceError) -> String {
    let cat = err.category().to_string();
    let url = match &err {
        SourceError::HttpStatus { url, .. } => Some(url.clone()),
        SourceError::Network { url, .. } => Some(url.clone()),
        SourceError::InvalidImage { url, .. } => Some(url.clone()),
        _ => None,
    };
    err_str(&cat, err.to_string(), url)
}

fn read_jstring(env: &mut JNIEnv, s: JString) -> Result<String, String> {
    env.get_string(&s)
        .map(|js| js.into())
        .map_err(|e| format!("invalid jstring: {e}"))
}

fn to_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    match env.new_string(s) {
        Ok(js) => js.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[derive(Serialize)]
struct CatalogSummaryItem {
    id: String,
    name: String,
    lang: String,
    base_url: String,
    nsfw: bool,
    headers: HashMap<String, String>,
}

pub fn init_catalog_bytes(bytes: &[u8]) -> String {
    let configs: Vec<SourceConfig> = match serde_json::from_slice(bytes) {
        Ok(c) => c,
        Err(e) => return err_str("config_error", format!("catalog parse failed: {e}"), None),
    };
    let summary: Vec<CatalogSummaryItem> = configs
        .iter()
        .map(|c| CatalogSummaryItem {
            id: c.id.clone(),
            name: c.name.clone(),
            lang: c.lang.clone(),
            base_url: c.base_url.clone(),
            nsfw: c.nsfw,
            headers: c.headers.clone(),
        })
        .collect();
    let reg = match SourceRegistry::from_configs_unverified(configs, 25) {
        Ok(r) => Arc::new(r),
        Err(e) => return source_err_json(e),
    };
    match registry_slot().write() {
        Ok(mut guard) => *guard = Some(reg),
        Err(_) => return err_str("config_error", "registry lock poisoned".to_string(), None),
    }
    ok_json(summary)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_RustSourcesBridge_nativeInitCatalog(
    mut env: JNIEnv,
    _class: JClass,
    catalog_json_bytes: JByteArray,
) -> jstring {
    let bytes = match env.convert_byte_array(&catalog_json_bytes) {
        Ok(b) => b,
        Err(e) => {
            let resp = err_str("config_error", format!("failed to read catalog bytes: {e}"), None);
            return to_jstring(&mut env, &resp);
        }
    };
    let resp = init_catalog_bytes(&bytes);
    to_jstring(&mut env, &resp)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_RustSourcesBridge_nativeSetClearance(
    mut env: JNIEnv,
    _class: JClass,
    host: JString,
    cookie_header: JString,
    user_agent: JString,
) {
    let Ok(host) = read_jstring(&mut env, host) else { return };
    let Ok(cookie) = read_jstring(&mut env, cookie_header) else { return };
    let Ok(ua) = read_jstring(&mut env, user_agent) else { return };
    if let Ok(reg) = current_registry() {
        reg.http_client().set_clearance(&host, &cookie, &ua);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_RustSourcesBridge_nativePopular(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    page: jint,
) -> jstring {
    let sid = match read_jstring(&mut env, source_id) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let src = match get_source(&sid) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let p = page.max(1) as u32;
    let resp = match runtime().block_on(src.popular(p)) {
        Ok(list) => ok_json(list),
        Err(e) => source_err_json(e),
    };
    to_jstring(&mut env, &resp)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_RustSourcesBridge_nativeSearch(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    query: JString,
    page: jint,
    filters_json: JString,
) -> jstring {
    let sid = match read_jstring(&mut env, source_id) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let q = match read_jstring(&mut env, query) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let fjson = read_jstring(&mut env, filters_json).unwrap_or_default();
    let filters: SearchFilters = if fjson.trim().is_empty() {
        SearchFilters::default()
    } else {
        serde_json::from_str(&fjson).unwrap_or_default()
    };
    let src = match get_source(&sid) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let p = page.max(1) as u32;
    let resp = match runtime().block_on(src.search(&q, p, &filters)) {
        Ok(list) => ok_json(list),
        Err(e) => source_err_json(e),
    };
    to_jstring(&mut env, &resp)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_RustSourcesBridge_nativeDetails(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    url: JString,
) -> jstring {
    let sid = match read_jstring(&mut env, source_id) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let u = match read_jstring(&mut env, url) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let src = match get_source(&sid) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let resp = match runtime().block_on(src.details(&u)) {
        Ok(m) => ok_json(m),
        Err(e) => source_err_json(e),
    };
    to_jstring(&mut env, &resp)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_RustSourcesBridge_nativeChapters(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    url: JString,
) -> jstring {
    let sid = match read_jstring(&mut env, source_id) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let u = match read_jstring(&mut env, url) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let src = match get_source(&sid) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let resp = match runtime().block_on(src.chapters(&u)) {
        Ok(ch) => ok_json(ch),
        Err(e) => source_err_json(e),
    };
    to_jstring(&mut env, &resp)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_RustSourcesBridge_nativePages(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    url: JString,
) -> jstring {
    let sid = match read_jstring(&mut env, source_id) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let u = match read_jstring(&mut env, url) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let src = match get_source(&sid) {
        Ok(s) => s,
        Err(e) => return to_jstring(&mut env, &err_str("config_error", e, None)),
    };
    let resp = match runtime().block_on(src.pages(&u)) {
        Ok(pages) => ok_json(pages),
        Err(e) => source_err_json(e),
    };
    to_jstring(&mut env, &resp)
}
