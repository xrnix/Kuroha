use fast_image_resize::images::Image;
use fast_image_resize::{
    create_srgb_mapper, Filter, FilterType, PixelComponentMapper, PixelType, ResizeAlg,
    ResizeOptions, Resizer,
};
use jni::objects::{JByteArray, JClass, JIntArray, JString};
use jni::sys::{jboolean, jbyteArray, jint, jintArray, jlong, jstring};
use jni::JNIEnv;
use scraper::{ElementRef, Html, Node, Selector};
use serde::Serialize;
use std::cell::RefCell;
use std::sync::OnceLock;
use zune_core::bytestream::ZCursor;
use zune_core::colorspace::ColorSpace;
use zune_core::options::DecoderOptions;
use zune_jpeg::JpegDecoder;

static SRGB_MAPPER: OnceLock<PixelComponentMapper> = OnceLock::new();

thread_local! {
    static RESIZER: RefCell<Resizer> = RefCell::new(Resizer::new());
}

fn srgb_mapper() -> &'static PixelComponentMapper {
    SRGB_MAPPER.get_or_init(create_srgb_mapper)
}

#[inline]
fn sinc(x: f64) -> f64 {
    if x == 0.0 {
        1.0
    } else {
        let px = x * std::f64::consts::PI;
        px.sin() / px
    }
}

fn lanczos2_filter(mut x: f64) -> f64 {
    x = x.abs();
    if x < 2.0 {
        sinc(x) * sinc(x * 0.5)
    } else {
        0.0
    }
}

fn resize_alg_for_id(kernel_id: jint) -> ResizeAlg {
    match kernel_id {
        0 => ResizeAlg::Nearest,
        1 => ResizeAlg::Convolution(FilterType::Bilinear),
        2 => ResizeAlg::Convolution(FilterType::Mitchell),
        3 => {
            let filter = Filter::new("Lanczos2", lanczos2_filter, 2.0)
                .expect("Lanczos2 filter support is valid");
            ResizeAlg::Convolution(FilterType::Custom(filter))
        }
        4 => ResizeAlg::Convolution(FilterType::Lanczos3),
        _ => ResizeAlg::Convolution(FilterType::Bilinear),
    }
}

/// High-speed ARM NEON / SIMD RGBA8888 image resizer supporting:
/// kernel_id: 0 = Nearest, 1 = Bilinear, 2 = Mitchell, 3 = Lanczos2, 4 = Lanczos3.
/// When `linear_light` is true (and kernel != Nearest), converts sRGB -> 16-bit linear light
/// before resampling and converts back to sRGB to prevent halftone/screentone darkening.
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeResizeRgba(
    env: JNIEnv,
    _class: JClass,
    src_rgba: JByteArray,
    src_width: jint,
    src_height: jint,
    dst_width: jint,
    dst_height: jint,
    kernel_id: jint,
    linear_light: jboolean,
) -> jbyteArray {
    let result = (|| -> Result<Vec<u8>, String> {
        if src_width <= 0 || src_height <= 0 || dst_width <= 0 || dst_height <= 0 {
            return Err("invalid dimensions".to_string());
        }
        let sw = src_width as u32;
        let sh = src_height as u32;
        let dw = dst_width as u32;
        let dh = dst_height as u32;

        let src_bytes = env
            .convert_byte_array(&src_rgba)
            .map_err(|e| format!("convert_byte_array failed: {e}"))?;
        let expected_len = (sw as usize)
            .checked_mul(sh as usize)
            .and_then(|n| n.checked_mul(4))
            .ok_or_else(|| "dimension overflow".to_string())?;
        if src_bytes.len() != expected_len {
            return Err("source byte length mismatch".to_string());
        }

        let options = ResizeOptions::new()
            .resize_alg(resize_alg_for_id(kernel_id))
            .use_alpha(false);
            .map_err(|e| format!("src image error: {e}"))?;
        let mut dst_img = Image::new(dw, dh, PixelType::U8x4);
        let options = ResizeOptions::new().resize_alg(resize_alg_for_id(kernel_id));

        if linear_light != 0 && kernel_id != 0 {
            let mapper = srgb_mapper();
            let mut lin_src = Image::new(sw, sh, PixelType::U16x4);
            mapper
                .forward_map(&src_img, &mut lin_src)
                .map_err(|e| format!("srgb->linear failed: {e}"))?;
            let mut lin_dst = Image::new(dw, dh, PixelType::U16x4);
            RESIZER.with(|r| {
                r.borrow_mut()
                    .resize(&lin_src, &mut lin_dst, Some(&options))
                    .map_err(|e| format!("linear resize failed: {e}"))
            })?;
            mapper
                .backward_map(&lin_dst, &mut dst_img)
                .map_err(|e| format!("linear->srgb failed: {e}"))?;
        } else {
            RESIZER.with(|r| {
                r.borrow_mut()
                    .resize(&src_img, &mut dst_img, Some(&options))
                    .map_err(|e| format!("resize failed: {e}"))
            })?;
        }

        Ok(dst_img.into_vec())
    })();

    match result {
        Ok(out) => match env.byte_array_from_slice(&out) {
            Ok(arr) => arr.into_raw(),
            Err(_) => std::ptr::null_mut(),
struct DecodedJpeg {
    width: u32,
    height: u32,
    rgba: Vec<u8>,
}

const MAX_RUST_JPEG_PIXELS: u64 = 24_000_000;

/// Returns true if the JPEG stream contains an embedded APP2 ICC_PROFILE segment.
/// Tagged JPEGs are delegated to Android's BitmapRegionDecoder so ICC color-space transforms apply;
/// untagged JPEGs are decoded natively via zune-jpeg with full 16-bit YCbCr precision.
fn jpeg_has_icc_profile(bytes: &[u8]) -> bool {
    if bytes.len() < 4 || bytes[0] != 0xFF || bytes[1] != 0xD8 {
        return false;
    }
    let mut i = 2usize;
    while i + 4 <= bytes.len() {
        while i < bytes.len() && bytes[i] == 0xFF {
            i += 1;
        }
        if i >= bytes.len() {
            break;
        }
        let marker = bytes[i];
        i += 1;
        if marker == 0xDA || marker == 0xD9 {
            // SOS or EOI: metadata markers are finished
            break;
        }
        if (0xD0..=0xD7).contains(&marker) || marker == 0x01 {
            continue;
        }
        if i + 2 > bytes.len() {
            break;
        }
        let seg_len = u16::from_be_bytes([bytes[i], bytes[i + 1]]) as usize;
        if seg_len < 2 || i + seg_len > bytes.len() {
            break;
        }
        if marker == 0xE2 && seg_len >= 14 {
            let payload = &bytes[i + 2..i + seg_len];
            if payload.starts_with(b"ICC_PROFILE\0") {
                return true;
            }
        }
        i += seg_len;
    }
    false
}

/// Decodes an untagged JPEG into a cached full-precision sRGB RGBA8888 buffer using zune-jpeg.
/// Returns a non-zero native handle on success, or 0 if the input is not a supported untagged JPEG.
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeJpegOpen(
    env: JNIEnv,
    _class: JClass,
    jpeg_bytes: JByteArray,
) -> jlong {
    let result = (|| -> Result<DecodedJpeg, String> {
        let bytes = env
            .convert_byte_array(&jpeg_bytes)
            .map_err(|e| format!("convert_byte_array failed: {e}"))?;
        if bytes.len() < 4 || bytes[0] != 0xFF || bytes[1] != 0xD8 {
            return Err("not a JPEG".to_string());
        }
        if jpeg_has_icc_profile(&bytes) {
            return Err("has embedded ICC profile".to_string());
        }
        let options = DecoderOptions::default()
            .jpeg_set_out_colorspace(ColorSpace::RGBA)
            .set_max_width(16384)
            .set_max_height(65536);
        let mut decoder = JpegDecoder::new_with_options(ZCursor::new(&bytes), options);
        decoder
            .decode_headers()
            .map_err(|e| format!("decode_headers failed: {e:?}"))?;
        let info = decoder.info().ok_or_else(|| "missing JPEG info".to_string())?;
        let w = info.width as u32;
        let h = info.height as u32;
        if w == 0 || h == 0 || (w as u64) * (h as u64) > MAX_RUST_JPEG_PIXELS {
            return Err("dimensions out of bounds".to_string());
        }
        let rgba = decoder
            .decode()
            .map_err(|e| format!("decode failed: {e:?}"))?;
        let expected = (w as usize)
            .checked_mul(h as usize)
            .and_then(|n| n.checked_mul(4))
            .ok_or_else(|| "size overflow".to_string())?;
        if rgba.len() != expected {
            return Err("decoded RGBA length mismatch".to_string());
        }
        Ok(DecodedJpeg {
            width: w,
            height: h,
            rgba,
        })
    })();

    match result {
        Ok(decoded) => Box::into_raw(Box::new(decoded)) as jlong,
        Err(_) => 0,
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeJpegDimensions(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jintArray {
    if handle == 0 {
        return std::ptr::null_mut();
    }
    let decoded = unsafe { &*(handle as *const DecodedJpeg) };
    let dims = [decoded.width as jint, decoded.height as jint];
    match env.new_int_array(2) {
        Ok(arr) => {
            if env.set_int_array_region(&arr, 0, &dims).is_ok() {
                arr.into_raw()
            } else {
                std::ptr::null_mut()
            }
        }
        Err(_) => std::ptr::null_mut(),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeJpegCropResize(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    left: jint,
    top: jint,
    width: jint,
    height: jint,
    dst_width: jint,
    dst_height: jint,
    kernel_id: jint,
    linear_light: jboolean,
) -> jbyteArray {
    if handle == 0 || width <= 0 || height <= 0 || dst_width <= 0 || dst_height <= 0 {
        return std::ptr::null_mut();
    }
    let decoded = unsafe { &*(handle as *const DecodedJpeg) };
    let result = (|| -> Result<Vec<u8>, String> {
        let img_w = decoded.width as usize;
        let img_h = decoded.height as usize;
        let x0 = (left.max(0) as usize).min(img_w);
        let y0 = (top.max(0) as usize).min(img_h);
        let x1 = ((left as i64 + width as i64).clamp(0, img_w as i64)) as usize;
        let y1 = ((top as i64 + height as i64).clamp(0, img_h as i64)) as usize;
        if x1 <= x0 || y1 <= y0 {
            return Err("empty crop".to_string());
        }
        let cw = x1 - x0;
        let ch = y1 - y0;
        let mut crop = Vec::with_capacity(cw * ch * 4);
        let src_stride = img_w * 4;
        let row_bytes = cw * 4;
        let col_off = x0 * 4;
        for y in y0..y1 {
            let start = y * src_stride + col_off;
            crop.extend_from_slice(&decoded.rgba[start..start + row_bytes]);
        }

        let dw = dst_width as u32;
        let dh = dst_height as u32;
        if dw == cw as u32 && dh == ch as u32 {
            return Ok(crop);
        }

        let src_img = Image::from_vec_u8(cw as u32, ch as u32, crop, PixelType::U8x4)
            .map_err(|e| format!("src crop error: {e}"))?;
        let mut dst_img = Image::new(dw, dh, PixelType::U8x4);
        let options = ResizeOptions::new()
            .resize_alg(resize_alg_for_id(kernel_id))
            .use_alpha(false);

        if linear_light != 0 && kernel_id != 0 {
            let mapper = srgb_mapper();
            let mut lin_src = Image::new(cw as u32, ch as u32, PixelType::U16x4);
            mapper
                .forward_map(&src_img, &mut lin_src)
                .map_err(|e| format!("srgb->linear failed: {e}"))?;
            let mut lin_dst = Image::new(dw, dh, PixelType::U16x4);
            RESIZER.with(|r| {
                r.borrow_mut()
                    .resize(&lin_src, &mut lin_dst, Some(&options))
                    .map_err(|e| format!("linear resize failed: {e}"))
            })?;
            mapper
                .backward_map(&lin_dst, &mut dst_img)
                .map_err(|e| format!("linear->srgb failed: {e}"))?;
        } else {
            RESIZER.with(|r| {
                r.borrow_mut()
                    .resize(&src_img, &mut dst_img, Some(&options))
                    .map_err(|e| format!("resize failed: {e}"))
            })?;
        }

        Ok(dst_img.into_vec())
    })();

    match result {
        Ok(out) => match env.byte_array_from_slice(&out) {
            Ok(arr) => arr.into_raw(),
            Err(_) => std::ptr::null_mut(),
        },
        Err(_) => std::ptr::null_mut(),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeJpegClose(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut DecodedJpeg));
        }
    }
}
        },
        Err(_) => std::ptr::null_mut(),
    }
}

#[inline]
fn is_not_white_rgba(px: &[u8], tol: u8) -> bool {
    let min_val = 255u8.saturating_sub(tol);
    px[0] < min_val || px[1] < min_val || px[2] < min_val || px[3] < min_val
}

/// Fast native 4-edge white border detector on contiguous RGBA8888 pixels.
/// Returns IntArray[left, top, right, bottom] in pixel coordinates, or null if no border exists
/// or if a margin exceeds 1/3 of the page dimension.
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeDetectTrimBounds(
    env: JNIEnv,
    _class: JClass,
    rgba: JByteArray,
    width: jint,
    height: jint,
    tolerance: jint,
) -> jintArray {
    if width <= 2 || height <= 2 {
        return std::ptr::null_mut();
    }
    let w = width as usize;
    let h = height as usize;
    let tol = tolerance.clamp(0, 255) as u8;

    let bytes = match env.convert_byte_array(&rgba) {
        Ok(b) => b,
        Err(_) => return std::ptr::null_mut(),
    };
    let expected = match w.checked_mul(h).and_then(|n| n.checked_mul(4)) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    if bytes.len() != expected {
        return std::ptr::null_mut();
    }

    let stride = w * 4;
    let max_x = w / 3;
    let max_y = h / 3;

    // Left edge
    let mut left = 0usize;
    let mut found_left = false;
    while left <= max_x {
        let mut hit = false;
        let col_off = left * 4;
        for y in 0..h {
            let idx = y * stride + col_off;
            if is_not_white_rgba(&bytes[idx..idx + 4], tol) {
                hit = true;
                break;
            }
        }
        if hit {
            found_left = true;
            break;
        }
        left += 1;
    }
    if !found_left {
        return std::ptr::null_mut();
    }

    // Right edge (distance from right side)
    let mut right_margin = 0usize;
    let mut found_right = false;
    while right_margin <= max_x {
        let x = w - 1 - right_margin;
        let mut hit = false;
        let col_off = x * 4;
        for y in 0..h {
            let idx = y * stride + col_off;
            if is_not_white_rgba(&bytes[idx..idx + 4], tol) {
                hit = true;
                break;
            }
        }
        if hit {
            found_right = true;
            break;
        }
        right_margin += 1;
    }
    if !found_right {
        return std::ptr::null_mut();
    }

    // Top edge
    let mut top = 0usize;
    let mut found_top = false;
    while top <= max_y {
        let row = &bytes[top * stride..(top + 1) * stride];
        let mut hit = false;
        for px in row.chunks_exact(4) {
            if is_not_white_rgba(px, tol) {
                hit = true;
                break;
            }
        }
        if hit {
            found_top = true;
            break;
        }
        top += 1;
    }
    if !found_top {
        return std::ptr::null_mut();
    }

    // Bottom edge (distance from bottom side)
    let mut bottom_margin = 0usize;
    let mut found_bottom = false;
    while bottom_margin <= max_y {
        let y = h - 1 - bottom_margin;
        let row = &bytes[y * stride..(y + 1) * stride];
        let mut hit = false;
        for px in row.chunks_exact(4) {
            if is_not_white_rgba(px, tol) {
                hit = true;
                break;
            }
        }
        if hit {
            found_bottom = true;
            break;
        }
        bottom_margin += 1;
    }
    if !found_bottom {
        return std::ptr::null_mut();
    }

    if left == 0 && top == 0 && right_margin == 0 && bottom_margin == 0 {
        return std::ptr::null_mut();
    }
    let right_px = w - right_margin;
    let bottom_px = h - bottom_margin;
    if right_px <= left || bottom_px <= top {
        return std::ptr::null_mut();
    }

    let out = [left as jint, top as jint, right_px as jint, bottom_px as jint];
    match env.new_int_array(4) {
        Ok(arr) => {
            if env.set_int_array_region(&arr, 0, &out).is_ok() {
                arr.into_raw()
            } else {
                std::ptr::null_mut()
            }
        }
        Err(_) => std::ptr::null_mut(),
    }
}

#[derive(Serialize)]
struct NovelSpanOut {
    t: &'static str,
    s: usize,
    e: usize,
}

#[derive(Serialize)]
struct NovelBlockOut {
    k: &'static str,
    l: u8,
    x: String,
    sp: Vec<NovelSpanOut>,
}

struct InlineBuilder {
    text: String,
    utf16_len: usize,
    spans: Vec<NovelSpanOut>,
}

impl InlineBuilder {
    fn new() -> Self {
        Self {
            text: String::new(),
            utf16_len: 0,
            spans: Vec::new(),
        }
    }

    fn push_str(&mut self, s: &str) {
        self.text.push_str(s);
        for ch in s.chars() {
            self.utf16_len += ch.len_utf16();
        }
    }

    fn push_normalized_text(&mut self, raw: &str) {
        let mut prev_ws = false;
        for ch in raw.chars() {
            if ch.is_whitespace() {
                if !prev_ws {
                    self.text.push(' ');
                    self.utf16_len += 1;
                    prev_ws = true;
                }
            } else {
                self.text.push(ch);
                self.utf16_len += ch.len_utf16();
                prev_ws = false;
            }
        }
    }

    fn finish_trimmed(self) -> Option<(String, Vec<NovelSpanOut>)> {
        let mut lead_bytes = 0usize;
        let mut lead_utf16 = 0usize;
        for (idx, ch) in self.text.char_indices() {
            if ch.is_whitespace() {
                lead_bytes = idx + ch.len_utf8();
                lead_utf16 += ch.len_utf16();
            } else {
                break;
            }
        }
        if lead_bytes >= self.text.len() {
            return None;
        }
        let mut trail_bytes = self.text.len();
        let mut trail_utf16 = 0usize;
        for (idx, ch) in self.text.char_indices().rev() {
            if idx < lead_bytes {
                break;
            }
            if ch.is_whitespace() {
                trail_bytes = idx;
                trail_utf16 += ch.len_utf16();
            } else {
                break;
            }
        }
        if lead_bytes >= trail_bytes {
            return None;
        }
        let trimmed = self.text[lead_bytes..trail_bytes].to_string();
        let trimmed_utf16_len = self.utf16_len.saturating_sub(lead_utf16 + trail_utf16);
        let mut adjusted = Vec::with_capacity(self.spans.len());
        for sp in self.spans {
            if sp.e <= lead_utf16 {
                continue;
            }
            let ns = sp.s.saturating_sub(lead_utf16);
            let ne = sp.e.saturating_sub(lead_utf16).min(trimmed_utf16_len);
            if ns < ne {
                adjusted.push(NovelSpanOut {
                    t: sp.t,
                    s: ns,
                    e: ne,
                });
            }
        }
        Some((trimmed, adjusted))
    }
}

fn is_ignored_tag(tag: &str) -> bool {
    matches!(tag, "script" | "style" | "noscript" | "nav" | "iframe")
}

fn walk_inline_node(node: ego_tree::NodeRef<'_, Node>, b: &mut InlineBuilder) {
    match node.value() {
        Node::Text(t) => b.push_normalized_text(t.text.as_ref()),
        Node::Element(el) => {
            let tag = el.name();
            if is_ignored_tag(tag) {
                return;
            }
            match tag {
                "br" => b.push_str("\n"),
                "b" | "strong" => {
                    let s = b.utf16_len;
                    for c in node.children() {
                        walk_inline_node(c, b);
                    }
                    let e = b.utf16_len;
                    if s < e {
                        b.spans.push(NovelSpanOut { t: "b", s, e });
                    }
                }
                "i" | "em" | "cite" => {
                    let s = b.utf16_len;
                    for c in node.children() {
                        walk_inline_node(c, b);
                    }
                    let e = b.utf16_len;
                    if s < e {
                        b.spans.push(NovelSpanOut { t: "i", s, e });
                    }
                }
                "u" => {
                    let s = b.utf16_len;
                    for c in node.children() {
                        walk_inline_node(c, b);
                    }
                    let e = b.utf16_len;
                    if s < e {
                        b.spans.push(NovelSpanOut { t: "u", s, e });
                    }
                }
                "s" | "del" | "strike" => {
                    let s = b.utf16_len;
                    for c in node.children() {
                        walk_inline_node(c, b);
                    }
                    let e = b.utf16_len;
                    if s < e {
                        b.spans.push(NovelSpanOut { t: "s", s, e });
                    }
                }
                "code" | "pre" => {
                    let s = b.utf16_len;
                    for c in node.children() {
                        walk_inline_node(c, b);
                    }
                    let e = b.utf16_len;
                    if s < e {
                        b.spans.push(NovelSpanOut { t: "m", s, e });
                    }
                }
                "ruby" => {
                    let mut rt_text = String::new();
                    for c in node.children() {
                        if let Node::Element(child_el) = c.value() {
                            match child_el.name() {
                                "rt" => {
                                    if let Some(el_ref) = ElementRef::wrap(c) {
                                        for t in el_ref.text() {
                                            rt_text.push_str(t);
                                        }
                                    }
                                    continue;
                                }
                                "rp" => continue,
                                _ => {}
                            }
                        }
                        walk_inline_node(c, b);
                    }
                    let rt_trimmed = rt_text.trim();
                    if !rt_trimmed.is_empty() {
                        let s = b.utf16_len;
                        b.push_str(" (");
                        b.push_str(rt_trimmed);
                        b.push_str(")");
                        let e = b.utf16_len;
                        b.spans.push(NovelSpanOut { t: "i", s, e });
                    }
                }
                _ => {
                    for c in node.children() {
                        walk_inline_node(c, b);
                    }
                }
            }
        }
        _ => {}
    }
}

fn collect_novel_blocks(container: ego_tree::NodeRef<'_, Node>, out: &mut Vec<NovelBlockOut>) {
    let mut inline_buf: Vec<ego_tree::NodeRef<'_, Node>> = Vec::new();

    let flush_inline = |buf: &mut Vec<ego_tree::NodeRef<'_, Node>>, out: &mut Vec<NovelBlockOut>| {
        if buf.is_empty() {
            return;
        }
        let mut b = InlineBuilder::new();
        for n in buf.drain(..) {
            walk_inline_node(n, &mut b);
        }
        if let Some((text, spans)) = b.finish_trimmed() {
            out.push(NovelBlockOut {
                k: "p",
                l: 0,
                x: text,
                sp: spans,
            });
        }
    };

    for child in container.children() {
        if let Node::Element(el) = child.value() {
            let tag = el.name();
            if is_ignored_tag(tag) {
                continue;
            }
            match tag {
                "h1" | "h2" | "h3" | "h4" | "h5" | "h6" => {
                    flush_inline(&mut inline_buf, out);
                    let level = tag.as_bytes()[1].saturating_sub(b'0').clamp(1, 6);
                    let mut b = InlineBuilder::new();
                    for c in child.children() {
                        walk_inline_node(c, &mut b);
                    }
                    if let Some((text, spans)) = b.finish_trimmed() {
                        out.push(NovelBlockOut {
                            k: "h",
                            l: level,
                            x: text,
                            sp: spans,
                        });
                    }
                }
                "hr" => {
                    flush_inline(&mut inline_buf, out);
                    out.push(NovelBlockOut {
                        k: "br",
                        l: 0,
                        x: String::new(),
                        sp: Vec::new(),
                    });
                }
                "blockquote" => {
                    flush_inline(&mut inline_buf, out);
                    let mut b = InlineBuilder::new();
                    for c in child.children() {
                        walk_inline_node(c, &mut b);
                    }
                    if let Some((text, spans)) = b.finish_trimmed() {
                        out.push(NovelBlockOut {
                            k: "q",
                            l: 0,
                            x: text,
                            sp: spans,
                        });
                    }
                }
                "p" | "li" => {
                    flush_inline(&mut inline_buf, out);
                    let mut b = InlineBuilder::new();
                    for c in child.children() {
                        walk_inline_node(c, &mut b);
                    }
                    if let Some((text, spans)) = b.finish_trimmed() {
                        if text == "***" || text == "* * *" || text == "---" {
                            out.push(NovelBlockOut {
                                k: "br",
                                l: 0,
                                x: String::new(),
                                sp: Vec::new(),
                            });
                        } else {
                            out.push(NovelBlockOut {
                                k: "p",
                                l: 0,
                                x: text,
                                sp: spans,
                            });
                        }
                    }
                }
                "div" | "section" | "article" | "main" | "header" | "footer" | "ul" | "ol" => {
                    flush_inline(&mut inline_buf, out);
                    collect_novel_blocks(child, out);
                }
                _ => inline_buf.push(child),
            }
        } else {
            inline_buf.push(child);
        }
    }
    flush_inline(&mut inline_buf, out);
}

/// Fast native HTML -> structured NovelBlock JSON parser using html5ever/scraper.
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeParseNovelHtml(
    mut env: JNIEnv,
    _class: JClass,
    html: JString,
) -> jstring {
    let input: String = match env.get_string(&html) {
        Ok(s) => s.into(),
        Err(_) => return std::ptr::null_mut(),
    };

    let doc = Html::parse_document(&input);
    let body_sel = Selector::parse("body").ok();
    let root_node = body_sel
        .as_ref()
        .and_then(|sel| doc.select(sel).next())
        .map(|el| *el)
        .unwrap_or_else(|| *doc.root_element());

    let mut blocks: Vec<NovelBlockOut> = Vec::new();
    collect_novel_blocks(root_node, &mut blocks);

    if blocks.is_empty() {
        let mut fallback = String::new();
        if let Some(el_ref) = ElementRef::wrap(root_node) {
            for t in el_ref.text() {
                fallback.push_str(t);
            }
        }
        let trimmed = fallback.trim();
        if !trimmed.is_empty() {
            for part in trimmed.split("\n\n") {
                let clean = part.trim();
                if !clean.is_empty() {
                    blocks.push(NovelBlockOut {
                        k: "p",
                        l: 0,
                        x: clean.to_string(),
                        sp: Vec::new(),
                    });
                }
            }
        }
    }

    match serde_json::to_string(&blocks) {
        Ok(json) => match env.new_string(json) {
            Ok(s) => s.into_raw(),
            Err(_) => std::ptr::null_mut(),
        },
        Err(_) => std::ptr::null_mut(),
    }
}

#[inline]
fn rgb_luma(r: u8, g: u8, b: u8) -> f32 {
    0.299 * (r as f32) + 0.587 * (g as f32) + 0.114 * (b as f32)
}

#[inline]
fn color_diff(r1: u8, g1: u8, b1: u8, r2: u8, g2: u8, b2: u8) -> u8 {
    let dr = r1.abs_diff(r2);
    let dg = g1.abs_diff(g2);
    let db = b1.abs_diff(b2);
    dr.max(dg).max(db)
}

/// Fast native speech-bubble background analyzer & smart flood-expander for in-bubble translation.
/// For each input rect [x0, y0, x1, y1], returns 8 ints:
/// [expLeft, expTop, expRight, expBottom, bgArgb, fgArgb, isSolid, needsOutline].
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_koitharu_kotatsu_core_parser_rust_KurohaRustBridge_nativeAnalyzeBubbles(
    env: JNIEnv,
    _class: JClass,
    rgba: JByteArray,
    width: jint,
    height: jint,
    rects: JIntArray,
) -> jintArray {
    if width <= 2 || height <= 2 {
        return std::ptr::null_mut();
    }
    let w = width as usize;
    let h = height as usize;

    let bytes = match env.convert_byte_array(&rgba) {
        Ok(b) => b,
        Err(_) => return std::ptr::null_mut(),
    };
    let expected = match w.checked_mul(h).and_then(|n| n.checked_mul(4)) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    if bytes.len() != expected {
        return std::ptr::null_mut();
    }

    let rect_len = match env.get_array_length(&rects) {
        Ok(n) if n > 0 && n % 4 == 0 => n as usize,
        _ => return std::ptr::null_mut(),
    };
    let mut rect_buf = vec![0i32; rect_len];
    if env.get_int_array_region(&rects, 0, &mut rect_buf).is_err() {
        return std::ptr::null_mut();
    }

    let stride = w * 4;
    let sample_px = |x: usize, y: usize| -> (u8, u8, u8, f32) {
        let idx = y * stride + x * 4;
        let r = bytes[idx];
        let g = bytes[idx + 1];
        let b = bytes[idx + 2];
        (r, g, b, rgb_luma(r, g, b))
    };

    let bubble_count = rect_len / 4;
    let mut out = Vec::with_capacity(bubble_count * 9);
    let mut samples: Vec<(u8, u8, u8, f32)> = Vec::with_capacity(256);

    for i in 0..bubble_count {
        let x0 = (rect_buf[i * 4].clamp(0, width - 1)) as usize;
        let y0 = (rect_buf[i * 4 + 1].clamp(0, height - 1)) as usize;
        let x1 = (rect_buf[i * 4 + 2].clamp((x0 + 1) as i32, width)) as usize;
        let y1 = (rect_buf[i * 4 + 3].clamp((y0 + 1) as i32, height)) as usize;

        samples.clear();
        let rw = x1.saturating_sub(x0).max(1);
        let rh = y1.saturating_sub(y0).max(1);
        let step_x = (rw / 20).max(1);
        let step_y = (rh / 20).max(1);

        // Sample border ring outside the tight OCR box (pads 2 and 4 px)
        for &pad in &[2usize, 4usize] {
            let bx0 = x0.saturating_sub(pad);
            let by0 = y0.saturating_sub(pad);
            let bx1 = (x1 + pad).min(w - 1);
            let by1 = (y1 + pad).min(h - 1);

            let mut x = bx0;
            while x <= bx1 {
                samples.push(sample_px(x, by0));
                samples.push(sample_px(x, by1));
                x += step_x;
            }
            let mut y = by0;
            while y <= by1 {
                samples.push(sample_px(bx0, y));
                samples.push(sample_px(bx1, y));
                y += step_y;
            }
        }

        if samples.is_empty() {
            out.extend_from_slice(&[
                x0 as i32,
                y0 as i32,
                x1 as i32,
                y1 as i32,
                0xFFFFFFFFu32 as i32,
                0xFF141416u32 as i32,
                1,
                0,
                1,
            ]);
            continue;
        }

        samples.sort_by(|a, b| a.3.partial_cmp(&b.3).unwrap_or(std::cmp::Ordering::Equal));
        let median_luma = samples[samples.len() / 2].3;

        // Isolate the background cluster (rejecting dark ink in light bubbles or light ink in dark bubbles)
        let cluster = if median_luma >= 128.0 {
            let start = (samples.len() * 4) / 10;
            &samples[start..]
        } else {
            let end = ((samples.len() * 6) / 10).max(1);
            &samples[..end]
        };

        let mid = cluster[cluster.len() / 2];
        let bg_r = mid.0;
        let bg_g = mid.1;
        let bg_b = mid.2;
        let bg_luma = mid.3;

        let mean_luma = cluster.iter().map(|s| s.3).sum::<f32>() / (cluster.len() as f32);
        let var = cluster
            .iter()
            .map(|s| {
                let d = s.3 - mean_luma;
                d * d
            })
            .sum::<f32>()
            / (cluster.len() as f32);
        let std_dev = var.sqrt();
        let is_solid = if std_dev < 24.0 { 1i32 } else { 0i32 };
        let needs_outline = if is_solid == 0 { 1i32 } else { 0i32 };

        let mut exp_l = x0;
        let mut exp_r = x1;
        let mut exp_t = y0;
        let mut exp_b = y1;

        if is_solid == 1 {
            let max_ex = ((rw as f32 * 0.28).clamp(4.0, 48.0)) as usize;
            let max_ey = ((rh as f32 * 0.22).clamp(4.0, 36.0)) as usize;
            let tol = 32u8;

            // Expand left
            for _ in 0..max_ex {
                if exp_l == 0 {
                    break;
                }
                let nx = exp_l - 1;
                let mut total = 0usize;
                let mut diff_cnt = 0usize;
                let mut y = y0;
                while y < y1 {
                    let (r, g, b, _) = sample_px(nx, y);
                    total += 1;
                    if color_diff(r, g, b, bg_r, bg_g, bg_b) > tol {
                        diff_cnt += 1;
                    }
                    y += step_y;
                }
                if total > 0 && diff_cnt * 5 > total {
                    break;
                }
                exp_l = nx;
            }

            // Expand right
            for _ in 0..max_ex {
                if exp_r >= w - 1 {
                    break;
                }
                let nx = exp_r;
                let mut total = 0usize;
                let mut diff_cnt = 0usize;
                let mut y = y0;
                while y < y1 {
                    let (r, g, b, _) = sample_px(nx, y);
                    total += 1;
                    if color_diff(r, g, b, bg_r, bg_g, bg_b) > tol {
                        diff_cnt += 1;
                    }
                    y += step_y;
                }
                if total > 0 && diff_cnt * 5 > total {
                    break;
                }
                exp_r = nx + 1;
            }

            // Expand top
            for _ in 0..max_ey {
                if exp_t == 0 {
                    break;
                }
                let ny = exp_t - 1;
                let mut total = 0usize;
                let mut diff_cnt = 0usize;
                let mut x = exp_l;
                while x < exp_r {
                    let (r, g, b, _) = sample_px(x, ny);
                    total += 1;
                    if color_diff(r, g, b, bg_r, bg_g, bg_b) > tol {
                        diff_cnt += 1;
                    }
                    x += step_x;
                }
                if total > 0 && diff_cnt * 5 > total {
                    break;
                }
                exp_t = ny;
            }

            // Expand bottom
            for _ in 0..max_ey {
                if exp_b >= h - 1 {
                    break;
                }
                let ny = exp_b;
                let mut total = 0usize;
                let mut diff_cnt = 0usize;
                let mut x = exp_l;
                while x < exp_r {
                    let (r, g, b, _) = sample_px(x, ny);
                    total += 1;
                    if color_diff(r, g, b, bg_r, bg_g, bg_b) > tol {
                        diff_cnt += 1;
                    }
                    x += step_x;
                }
                if total > 0 && diff_cnt * 5 > total {
                    break;
                }
                exp_b = ny + 1;
            }

            // Keep a 3 px safety inset from dark bubble outlines on expanded sides
            if exp_l + 3 < x0 {
                exp_l += 3;
            }
            if exp_r > x1 + 3 {
                exp_r -= 3;
            }
            if exp_t + 3 < y0 {
                exp_t += 3;
            }
            if exp_b > y1 + 3 {
                exp_b -= 3;
            }
        }

        // Classify oval speech bubble vs. rectangular narration box via corner matching
        let is_oval: i32 = if is_solid == 1 && exp_r > exp_l + 10 && exp_b > exp_t + 10 {
            let ew = exp_r - exp_l;
            let eh = exp_b - exp_t;
            let cx_off = (ew / 16).max(1);
            let cy_off = (eh / 16).max(1);
            let corners = [
                (exp_l + cx_off, exp_t + cy_off),
                (exp_r.saturating_sub(1 + cx_off), exp_t + cy_off),
                (exp_l + cx_off, exp_b.saturating_sub(1 + cy_off)),
                (exp_r.saturating_sub(1 + cx_off), exp_b.saturating_sub(1 + cy_off)),
            ];
            let mut outside_corners = 0usize;
            for (cx, cy) in corners {
                let (r, g, b, _) = sample_px(cx.min(w - 1), cy.min(h - 1));
                if color_diff(r, g, b, bg_r, bg_g, bg_b) > 36 {
                    outside_corners += 1;
                }
            }
            if outside_corners >= 2 { 1 } else { 0 }
        } else {
            0
        };

        let bg_argb: u32 = 0xFF00_0000
            | ((bg_r as u32) << 16)
            | ((bg_g as u32) << 8)
            | (bg_b as u32);
        let fg_argb: u32 = if bg_luma > 135.0 {
            0xFF14_1416
        } else {
            0xFFF7_F7F7
        };

        out.extend_from_slice(&[
            exp_l as i32,
            exp_t as i32,
            exp_r as i32,
            exp_b as i32,
            bg_argb as i32,
            fg_argb as i32,
            is_solid,
            needs_outline,
            is_oval,
        ]);
    }

    match env.new_int_array(out.len() as i32) {
        Ok(arr) => {
            if env.set_int_array_region(&arr, 0, &out).is_ok() {
                arr.into_raw()
            } else {
                std::ptr::null_mut()
            }
        }
        Err(_) => std::ptr::null_mut(),
    }
}
