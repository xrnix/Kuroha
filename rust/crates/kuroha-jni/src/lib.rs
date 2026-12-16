use jni::objects::{JClass, JString};
use jni::sys::{jbyteArray, jint, jlong, jstring};
use jni::JNIEnv;
use kuroha_sources::error::SourceError;
use kuroha_sources::model::{Chapter, CmsEngine, Manga, Page, SearchFilters, SignedIndex};
use kuroha_sources::{ConfiguredSource, MangaSource, SourceRegistry};
use serde::Serialize;
use std::collections::{HashMap, HashSet};
use std::sync::{Arc, Mutex, OnceLock, RwLock};
use tokio::runtime::Runtime;
use tokio::sync::watch;

static RUNTIME: OnceLock<Runtime> = OnceLock::new();
static REGISTRY: OnceLock<RwLock<Option<Arc<SourceRegistry>>>> = OnceLock::new();

type ImageOutcome = Result<Arc<Vec<u8>>, String>;
static IMAGE_FLIGHTS: OnceLock<Mutex<HashMap<String, watch::Receiver<Option<ImageOutcome>>>>> =
    OnceLock::new();

fn runtime() -> &'static Runtime {
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(6)
            .thread_stack_size(2 * 1024 * 1024)
            .thread_name("kuroha-rust-src")
            .enable_all()
            .build()
            .expect("failed to create tokio runtime")
    })
}

fn registry_lock() -> &'static RwLock<Option<Arc<SourceRegistry>>> {
    REGISTRY.get_or_init(|| RwLock::new(None))
}

fn image_flights() -> &'static Mutex<HashMap<String, watch::Receiver<Option<ImageOutcome>>>> {
    IMAGE_FLIGHTS.get_or_init(|| Mutex::new(HashMap::new()))
}

fn current_registry() -> Result<Arc<SourceRegistry>, String> {
    let guard = registry_lock()
        .read()
        .map_err(|_| "registry lock poisoned".to_string())?;
    guard
        .as_ref()
        .cloned()
        .ok_or_else(|| "no verified source repository loaded".to_string())
}

fn instantiate_source(source_id: &str) -> Result<ConfiguredSource, String> {
    let reg = current_registry()?;
    reg.instantiate(source_id)
        .ok_or_else(|| format!("source not found: {source_id}"))
}

fn resolve_source_url(raw: &str, base_url: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed.starts_with("http://")
        || trimmed.starts_with("https://")
    {
        return trimmed.to_string();
    }
    if trimmed.starts_with("//") {
        return format!("https:{trimmed}");
    }
    let base = base_url.trim_end_matches('/');
    if trimmed.starts_with('/') && !base.is_empty() {
        return format!("{base}{trimmed}");
    }
    trimmed.to_string()
}

fn extract_num_from_url(url: &str) -> Option<f32> {
    let lower = url.to_ascii_lowercase();
    for marker in ["chapter-", "chapter_", "chap-", "ch-", "ch_", "ep-", "episode-", "/c"] {
        if let Some(pos) = lower.rfind(marker) {
            let rest = &lower[pos + marker.len()..];
            let num_str: String = rest
                .chars()
                .take_while(|c| c.is_ascii_digit() || *c == '.')
                .collect();
            if let Ok(v) = num_str.trim_end_matches('.').parse::<f32>() {
                if v.is_finite() && v >= 0.0 {
                    return Some(v);
                }
            }
        }
    }
    None
}

fn clean_chapters(chaps: Vec<Chapter>) -> Vec<Chapter> {
    let mut out = Vec::with_capacity(chaps.len());
    let mut seen_urls = HashSet::with_capacity(chaps.len());
    let mut seen_nums: HashSet<(Option<String>, i64)> = HashSet::with_capacity(chaps.len());
    for c in chaps {
        if kuroha_sources::html::is_badge_text(&c.name) {
            continue;
        }
        if !seen_urls.insert(c.url.clone()) {
            continue;
        }
        let num = c
            .number
            .filter(|n| n.is_finite() && *n >= 0.0)
            .or_else(|| extract_num_from_url(&c.url));
        if let Some(n) = num {
            let key = (n * 100.0).round() as i64;
            if !seen_nums.insert((c.branch.clone(), key)) {
                continue;
            }
        }
        out.push(c);
    }
    out
}

#[derive(Serialize)]
struct SourceSummary {
    id: String,
    name: String,
    lang: String,
    base_url: String,
    nsfw: bool,
    requires_webview: bool,
    engine: Option<CmsEngine>,
    headers: HashMap<String, String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    icon_url: Option<String>,
}

#[derive(Serialize)]
struct DetailsAndChapters {
    details: Option<Manga>,
    chapters: Vec<Chapter>,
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
    status: Option<u16>,
    url: Option<String>,
    cloudflare: bool,
}

fn ok_json<T: Serialize>(data: T) -> String {
    serde_json::to_string(&OkEnvelope { ok: true, data })
        .unwrap_or_else(|e| err_plain(&format!("serialization failed: {e}")))
}

fn err_source(e: &SourceError) -> String {
    let (status, url, cloudflare) = match e {
        SourceError::HttpStatus {
            status,
            url,
            cloudflare,
        } => (Some(*status), Some(url.clone()), *cloudflare),
        SourceError::Network { url, .. } => (None, Some(url.clone()), false),
        SourceError::InvalidImage { url, .. } => (None, Some(url.clone()), false),
        _ => (None, None, false),
    };
    serde_json::to_string(&ErrEnvelope {
        ok: false,
        error: e.to_string(),
        category: e.category().to_string(),
        status,
        url,
        cloudflare,
    })
    .unwrap_or_else(|_| r#"{"ok":false,"error":"internal error","category":"config_error","cloudflare":false}"#.to_string())
}

fn err_plain(msg: &str) -> String {
    serde_json::to_string(&ErrEnvelope {
        ok: false,
        error: msg.to_string(),
        category: "config_error".to_string(),
        status: None,
        url: None,
        cloudflare: false,
    })
    .unwrap_or_else(|_| r#"{"ok":false,"error":"internal error","category":"config_error","cloudflare":false}"#.to_string())
}

fn get_string(env: &mut JNIEnv, s: &JString) -> Result<String, String> {
    env.get_string(s)
        .map(|js| js.into())
        .map_err(|e| format!("failed to read JNI string: {e}"))
}

fn to_jstring(env: &mut JNIEnv, s: String) -> jstring {
    match env.new_string(s) {
        Ok(js) => js.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn load_signed_index_impl(
    signed_str: &str,
    pk_str: &str,
    timeout_secs: jlong,
) -> Result<String, String> {
    let signed: SignedIndex = serde_json::from_str(signed_str)
        .map_err(|e| format!("invalid signed index JSON: {e}"))?;
    let timeout = if timeout_secs > 0 {
        timeout_secs as u64
    } else {
        30
    };
    let reg = SourceRegistry::from_signed_index(&signed, pk_str, timeout)
        .map_err(|e| err_source(&e))?;
    let summaries: Vec<SourceSummary> = reg
        .configs()
        .iter()
        .map(|c| SourceSummary {
            id: c.id.clone(),
            name: c.name.clone(),
            lang: c.lang.clone(),
            base_url: c.base_url.clone(),
            nsfw: c.nsfw,
            requires_webview: c.requires_webview,
            engine: c.engine,
            headers: c.headers.clone(),
            icon_url: c.icon_url.clone(),
        })
        .collect();
    let mut guard = registry_lock()
        .write()
        .map_err(|_| err_plain("registry lock poisoned"))?;
    *guard = Some(Arc::new(reg));
    Ok(ok_json(summaries))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeLoadSignedIndex(
    mut env: JNIEnv,
    _class: JClass,
    signed_json: JString,
    public_key_b64: JString,
    timeout_secs: jlong,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let signed_str = get_string(&mut env, &signed_json)?;
        let pk_str = get_string(&mut env, &public_key_b64)?;
        load_signed_index_impl(&signed_str, &pk_str, timeout_secs)
    })();

    let out = match result {
        Ok(s) => s,
        Err(e) if e.starts_with('{') => e,
        Err(e) => err_plain(&e),
    };
    to_jstring(&mut env, out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeLoadSignedIndexFromFile(
    mut env: JNIEnv,
    _class: JClass,
    file_path: JString,
    public_key_b64: JString,
    timeout_secs: jlong,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let path_str = get_string(&mut env, &file_path)?;
        let pk_str = get_string(&mut env, &public_key_b64)?;
        let signed_str = std::fs::read_to_string(&path_str)
            .map_err(|e| format!("failed to read index file {path_str}: {e}"))?;
        load_signed_index_impl(&signed_str, &pk_str, timeout_secs)
    })();

    let out = match result {
        Ok(s) => s,
        Err(e) if e.starts_with('{') => e,
        Err(e) => err_plain(&e),
    };
    to_jstring(&mut env, out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeClearIndex(
    _env: JNIEnv,
    _class: JClass,
) {
    if let Ok(mut guard) = registry_lock().write() {
        *guard = None;
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeInjectCookies(
    mut env: JNIEnv,
    _class: JClass,
    host: JString,
    cookie_header: JString,
    user_agent: JString,
) {
    let Ok(host_str) = get_string(&mut env, &host) else {
        return;
    };
    let Ok(cookie_str) = get_string(&mut env, &cookie_header) else {
        return;
    };
    let Ok(ua_str) = get_string(&mut env, &user_agent) else {
        return;
    };
    if let Ok(reg) = current_registry() {
        reg.http_client()
            .set_domain_clearance(&host_str, cookie_str, ua_str);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativePopular(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    page: jint,
) -> jstring {
    let out = match get_string(&mut env, &source_id).and_then(|id| instantiate_source(&id)) {
        Ok(src) => {
            let p = if page < 1 { 1 } else { page as u32 };
            match runtime().block_on(src.popular(p)) {
                Ok(list) => ok_json(list),
                Err(e) => err_source(&e),
            }
        }
        Err(e) => err_plain(&e),
    };
    to_jstring(&mut env, out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeSearch(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    query: JString,
    page: jint,
    filters_json: JString,
) -> jstring {
    let out = (|| -> Result<String, String> {
        let id = get_string(&mut env, &source_id)?;
        let q = get_string(&mut env, &query)?;
        let f_str = get_string(&mut env, &filters_json)?;
        let filters: SearchFilters = if f_str.trim().is_empty() {
            SearchFilters::default()
        } else {
            serde_json::from_str(&f_str).unwrap_or_default()
        };
        let src = instantiate_source(&id)?;
        let p = if page < 1 { 1 } else { page as u32 };
        let is_latest_browse = q.trim().is_empty()
            && matches!(filters.sort.as_deref(), Some("latest" | "updated"));
        let res = runtime().block_on(async {
            if is_latest_browse {
                match src.search("", p, &filters).await {
                    Ok(v) if !v.is_empty() => Ok(v),
                    _ => src.popular(p).await,
                }
            } else {
                src.search(&q, p, &filters).await
            }
        });
        match res {
            Ok(list) => Ok(ok_json(list)),
            Err(e) => Ok(err_source(&e)),
        }
    })();
    let out = out.unwrap_or_else(|e| err_plain(&e));
    to_jstring(&mut env, out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeDetails(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    url: JString,
) -> jstring {
    let out = (|| -> Result<String, String> {
        let id = get_string(&mut env, &source_id)?;
        let raw_u = get_string(&mut env, &url)?;
        let src = instantiate_source(&id)?;
        let u = resolve_source_url(&raw_u, &src.config().base_url);
        match runtime().block_on(src.details(&u)) {
            Ok(manga) => Ok(ok_json(manga)),
            Err(e) => Ok(err_source(&e)),
        }
    })();
    let out = out.unwrap_or_else(|e| err_plain(&e));
    to_jstring(&mut env, out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeChapters(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    url: JString,
) -> jstring {
    let out = (|| -> Result<String, String> {
        let id = get_string(&mut env, &source_id)?;
        let raw_u = get_string(&mut env, &url)?;
        let src = instantiate_source(&id)?;
        let u = resolve_source_url(&raw_u, &src.config().base_url);
        match runtime().block_on(src.chapters(&u)) {
            Ok(list) => Ok(ok_json(clean_chapters(list))),
            Err(e) => Ok(err_source(&e)),
        }
    })();
    let out = out.unwrap_or_else(|e| err_plain(&e));
    to_jstring(&mut env, out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeDetailsAndChapters(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    url: JString,
) -> jstring {
    let out = (|| -> Result<String, String> {
        let id = get_string(&mut env, &source_id)?;
        let raw_u = get_string(&mut env, &url)?;
        let src = instantiate_source(&id)?;
        let u = resolve_source_url(&raw_u, &src.config().base_url);
        // Run details + chapters concurrently; HttpClient deduplicates identical GET URLs.
        let (details_res, chaps_res) =
            runtime().block_on(async { tokio::join!(src.details(&u), src.chapters(&u)) });
        match chaps_res {
            Ok(chaps) => Ok(ok_json(DetailsAndChapters {
                details: details_res.ok(),
                chapters: clean_chapters(chaps),
            })),
            Err(e) => Ok(err_source(&e)),
        }
    })();
    let out = out.unwrap_or_else(|e| err_plain(&e));
    to_jstring(&mut env, out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativePages(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    url: JString,
) -> jstring {
    let out = (|| -> Result<String, String> {
        let id = get_string(&mut env, &source_id)?;
        let raw_u = get_string(&mut env, &url)?;
        let src = instantiate_source(&id)?;
        let u = resolve_source_url(&raw_u, &src.config().base_url);
        match runtime().block_on(src.pages(&u)) {
            Ok(list) => Ok(ok_json(list)),
            Err(e) => Ok(err_source(&e)),
        }
    })();
    let out = out.unwrap_or_else(|e| err_plain(&e));
    to_jstring(&mut env, out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeFetchImage(
    mut env: JNIEnv,
    _class: JClass,
    source_id: JString,
    page_json: JString,
) -> jbyteArray {
    let res = (|| -> ImageOutcome {
        let id = get_string(&mut env, &source_id).map_err(|e| format!("ERR|{e}"))?;
        let p_str = get_string(&mut env, &page_json).map_err(|e| format!("ERR|{e}"))?;
        let mut page: Page =
            serde_json::from_str(&p_str).map_err(|e| format!("ERR|invalid page JSON: {e}"))?;
        let src = instantiate_source(&id).map_err(|e| format!("ERR|{e}"))?;
        page.image_url = resolve_source_url(&page.image_url, &src.config().base_url);

        // Coalesce concurrent requests for the same (source_id, image_url) into 1 network fetch.
        let flight_key = format!("{id}::{}", page.image_url);
        let (tx_opt, mut rx) = {
            let mut map = image_flights()
                .lock()
                .map_err(|_| "ERR|image flights lock poisoned".to_string())?;
            if let Some(existing_rx) = map.get(&flight_key) {
                (None, existing_rx.clone())
            } else {
                let (tx, rx) = watch::channel(None);
                map.insert(flight_key.clone(), rx.clone());
                (Some(tx), rx)
            }
        };

        if let Some(tx) = tx_opt {
            let outcome: ImageOutcome = match runtime().block_on(src.fetch_image(&page)) {
                Ok(img) => Ok(Arc::new(img.bytes)),
                Err(SourceError::HttpStatus {
                    status,
                    url,
                    cloudflare: true,
                }) => Err(format!("CLOUDFLARE|{url}|HTTP {status} Cloudflare challenge")),
                Err(SourceError::HttpStatus { status, url, .. }) => {
                    Err(format!("HTTP|{status}|{url}|HTTP {status}"))
                }
                Err(e) => Err(format!("ERR|{e}")),
            };
            let _ = tx.send(Some(outcome.clone()));
            if let Ok(mut map) = image_flights().lock() {
                map.remove(&flight_key);
            }
            outcome
        } else {
            runtime().block_on(async move {
                loop {
                    if let Some(val) = rx.borrow().clone() {
                        return val;
                    }
                    if rx.changed().await.is_err() {
                        return Err("ERR|in-flight image fetch cancelled".to_string());
                    }
                }
            })
        }
    })();

    match res {
        Ok(bytes) => match env.byte_array_from_slice(&bytes) {
            Ok(arr) => arr.into_raw(),
            Err(e) => {
                let _ = env.throw_new(
                    "java/io/IOException",
                    format!("ERR|JNI byte array failed: {e}"),
                );
                std::ptr::null_mut()
            }
        },
        Err(msg) => {
            let _ = env.throw_new("java/io/IOException", msg);
            std::ptr::null_mut()
        }
    }
}
