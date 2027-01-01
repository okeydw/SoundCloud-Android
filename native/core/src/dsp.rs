use sc_dsp::{DspControl, DspPipeline, EQ_BANDS, EqParams, FxSettings};
use std::collections::HashMap;
use std::ffi::{CString, c_char};
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, LazyLock, Mutex, PoisonError, RwLock, TryLockError};

const SHARDS: usize = 16;

struct PipelineSlot {
    pipeline: DspPipeline,
    scratch: Vec<f32>,
}

struct RegisteredDsp {
    slot: Arc<Mutex<PipelineSlot>>,
    control: DspControl,
}

static NEXT_HANDLE: AtomicU64 = AtomicU64::new(1);
static REGISTRY: LazyLock<[RwLock<HashMap<u64, RegisteredDsp>>; SHARDS]> =
    LazyLock::new(|| std::array::from_fn(|_| RwLock::new(HashMap::new())));

fn shard(handle: u64) -> &'static RwLock<HashMap<u64, RegisteredDsp>> {
    &REGISTRY[(handle as usize) & (SHARDS - 1)]
}

fn with_entry<R>(handle: u64, f: impl FnOnce(&RegisteredDsp) -> R) -> Option<R> {
    if handle == 0 {
        return None;
    }
    let map = shard(handle).read().unwrap_or_else(PoisonError::into_inner);
    map.get(&handle).map(f)
}

fn sanitize_f32(sample: f32) -> f32 {
    if sample.is_finite() { sample } else { 0.0 }
}

fn to_c_string(value: String) -> *mut c_char {
    CString::new(value)
        .map(CString::into_raw)
        .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_dsp_create(sample_rate: u32, channels: u16) -> u64 {
    catch_unwind(AssertUnwindSafe(|| {
        if sample_rate == 0 || channels == 0 || channels > 8 {
            return 0;
        }
        let control = DspControl::new();
        let pipeline = DspPipeline::new(sample_rate, usize::from(channels), control.clone());
        let slot = Arc::new(Mutex::new(PipelineSlot {
            pipeline,
            scratch: Vec::with_capacity(4096 * usize::from(channels)),
        }));
        let handle = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
        shard(handle)
            .write()
            .unwrap_or_else(PoisonError::into_inner)
            .insert(handle, RegisteredDsp { slot, control });
        handle
    }))
    .unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_dsp_destroy(handle: u64) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if handle == 0 {
            return;
        }
        let removed = shard(handle)
            .write()
            .unwrap_or_else(PoisonError::into_inner)
            .remove(&handle);
        drop(removed);
    }));
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_dsp_reset(handle: u64) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        let slot = with_entry(handle, |e| Arc::clone(&e.slot));
        if let Some(slot) = slot {
            let mut guard = slot.lock().unwrap_or_else(PoisonError::into_inner);
            guard.pipeline.reset();
        }
    }));
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_dsp_is_bypassed(handle: u64) -> u8 {
    catch_unwind(AssertUnwindSafe(|| {
        if handle == 0 {
            return 1;
        }
        match shard(handle).try_read() {
            Ok(map) => match map.get(&handle) {
                Some(entry) => u8::from(entry.control.is_effectively_bypassed()),
                None => 1,
            },
            Err(TryLockError::WouldBlock) => 0,
            Err(TryLockError::Poisoned(_)) => 1,
        }
    }))
    .unwrap_or(1)
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn scd_dsp_set_eq(
    handle: u64,
    enabled: u8,
    gains10: *const f64,
    has_preamp: u8,
    preamp: f64,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if gains10.is_null() {
            return;
        }
        let raw = unsafe { std::slice::from_raw_parts(gains10, EQ_BANDS) };
        let clamped = sc_dsp::eq::band_gains(raw);
        let preamp_opt = if has_preamp != 0 && preamp.is_finite() {
            Some(preamp)
        } else {
            None
        };
        let resolved = sc_dsp::eq::resolve_preamp(&clamped, preamp_opt);
        with_entry(handle, |entry| {
            entry.control.set_eq(EqParams {
                enabled: enabled != 0,
                gains: clamped,
                preamp: resolved,
            });
        });
    }));
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_dsp_set_fx(
    handle: u64,
    premium: u8,
    reverb: f32,
    room: f32,
    warmth: f32,
    eight_d: u8,
    eight_d_hz: f32,
    bass_db: f32,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        with_entry(handle, |entry| {
            entry.control.set_premium(premium != 0);
            entry.control.set_fx(FxSettings {
                reverb: if reverb.is_finite() { reverb } else { 0.0 },
                room: if room.is_finite() { room } else { 0.5 },
                warmth: if warmth.is_finite() { warmth } else { 0.55 },
                eight_d: eight_d != 0,
                eight_d_hz: if eight_d_hz.is_finite() {
                    eight_d_hz
                } else {
                    0.15
                },
                bass_db: if bass_db.is_finite() { bass_db } else { 0.0 },
            });
        });
    }));
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_dsp_set_gain(handle: u64, gain: f32) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        let g = if gain.is_finite() { gain } else { 1.0 };
        with_entry(handle, |entry| {
            entry.control.set_gain(g);
        });
    }));
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn scd_dsp_process_interleaved_f32(
    handle: u64,
    ptr: *mut f32,
    frames: u32,
    channels: u16,
) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        if handle == 0 || ptr.is_null() || channels == 0 {
            return -1;
        }
        if !(ptr as usize).is_multiple_of(std::mem::align_of::<f32>()) {
            return -1;
        }
        if frames == 0 {
            return 0;
        }
        let Some(total_u32) = frames.checked_mul(u32::from(channels)) else {
            return -2;
        };
        let total = total_u32 as usize;
        if total > (isize::MAX as usize) / std::mem::size_of::<f32>() {
            return -2;
        }
        let slot = match shard(handle).try_read() {
            Ok(map) => match map.get(&handle) {
                Some(entry) => Arc::clone(&entry.slot),
                None => return -3,
            },
            Err(TryLockError::WouldBlock) => return -7,
            Err(TryLockError::Poisoned(_)) => return -4,
        };
        let mut guard = match slot.try_lock() {
            Ok(g) => g,
            Err(TryLockError::WouldBlock) => return -7,
            Err(TryLockError::Poisoned(_)) => return -4,
        };
        if usize::from(channels) != guard.pipeline.channels() {
            return -5;
        }
        let slice = unsafe { std::slice::from_raw_parts_mut(ptr, total) };
        for s in slice.iter_mut() {
            if !s.is_finite() {
                *s = 0.0;
            }
        }
        guard.pipeline.process_interleaved(slice);
        0
    }))
    .unwrap_or(-6)
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn scd_dsp_process_interleaved_i16(
    handle: u64,
    ptr: *mut i16,
    frames: u32,
    channels: u16,
) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        if handle == 0 || ptr.is_null() || channels == 0 {
            return -1;
        }
        if !(ptr as usize).is_multiple_of(std::mem::align_of::<i16>()) {
            return -1;
        }
        if frames == 0 {
            return 0;
        }
        let Some(total_u32) = frames.checked_mul(u32::from(channels)) else {
            return -2;
        };
        let total = total_u32 as usize;
        if total > (isize::MAX as usize) / std::mem::size_of::<f32>() {
            return -2;
        }
        let slot = match shard(handle).try_read() {
            Ok(map) => match map.get(&handle) {
                Some(entry) => Arc::clone(&entry.slot),
                None => return -3,
            },
            Err(TryLockError::WouldBlock) => return -7,
            Err(TryLockError::Poisoned(_)) => return -4,
        };
        let mut guard = match slot.try_lock() {
            Ok(g) => g,
            Err(TryLockError::WouldBlock) => return -7,
            Err(TryLockError::Poisoned(_)) => return -4,
        };
        if usize::from(channels) != guard.pipeline.channels() {
            return -5;
        }
        if guard.scratch.len() < total {
            guard.scratch.resize(total, 0.0);
        }
        let samples = unsafe { std::slice::from_raw_parts_mut(ptr, total) };
        let scale = 1.0f32 / 32768.0f32;
        for (dst, src) in guard.scratch[..total].iter_mut().zip(samples.iter()) {
            *dst = f32::from(*src) * scale;
        }
        let PipelineSlot { pipeline, scratch } = &mut *guard;
        pipeline.process_interleaved(&mut scratch[..total]);
        for (dst, src) in samples.iter_mut().zip(scratch[..total].iter()) {
            let v = if src.is_finite() {
                src.clamp(-1.0, 1.0)
            } else {
                0.0
            };
            *dst = (v * 32767.0).round() as i16;
        }
        0
    }))
    .unwrap_or(-6)
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn scd_dsp_process_planar_f32(
    handle: u64,
    planes: *const *mut f32,
    frames: u32,
    channels: u16,
) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        if handle == 0 || planes.is_null() || channels == 0 || channels > 8 {
            return -1;
        }
        if frames == 0 {
            return 0;
        }
        let ch = usize::from(channels);
        let n_frames = frames as usize;
        let Some(total_u32) = frames.checked_mul(u32::from(channels)) else {
            return -2;
        };
        let total = total_u32 as usize;
        if total > (isize::MAX as usize) / std::mem::size_of::<f32>() {
            return -2;
        }
        let plane_slice = unsafe { std::slice::from_raw_parts(planes, ch) };
        for &p in plane_slice {
            if p.is_null() {
                return -1;
            }
        }
        let slot = match shard(handle).try_read() {
            Ok(map) => match map.get(&handle) {
                Some(entry) => Arc::clone(&entry.slot),
                None => return -3,
            },
            Err(TryLockError::WouldBlock) => return -7,
            Err(TryLockError::Poisoned(_)) => return -4,
        };
        let mut guard = match slot.try_lock() {
            Ok(g) => g,
            Err(TryLockError::WouldBlock) => return -7,
            Err(TryLockError::Poisoned(_)) => return -4,
        };
        if ch != guard.pipeline.channels() {
            return -5;
        }
        if guard.scratch.len() < total {
            guard.scratch.resize(total, 0.0);
        }
        for c in 0..ch {
            let src = unsafe { std::slice::from_raw_parts(plane_slice[c], n_frames) };
            for i in 0..n_frames {
                guard.scratch[i * ch + c] = sanitize_f32(src[i]);
            }
        }
        let PipelineSlot { pipeline, scratch } = &mut *guard;
        pipeline.process_interleaved(&mut scratch[..total]);
        for c in 0..ch {
            let dst = unsafe { std::slice::from_raw_parts_mut(plane_slice[c], n_frames) };
            for i in 0..n_frames {
                dst[i] = sanitize_f32(scratch[i * ch + c]);
            }
        }
        0
    }))
    .unwrap_or(-6)
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_dsp_stats_json(handle: u64) -> *mut c_char {
    catch_unwind(AssertUnwindSafe(|| {
        let json = with_entry(handle, |entry| {
            serde_json::to_string(&entry.control.stats().snapshot()).ok()
        })
        .flatten();
        json.map(to_c_string).unwrap_or(std::ptr::null_mut())
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_dsp_trace_json(handle: u64) -> *mut c_char {
    catch_unwind(AssertUnwindSafe(|| {
        let json = with_entry(handle, |entry| {
            serde_json::to_string(&entry.control.trace().dump()).ok()
        })
        .flatten();
        json.map(to_c_string).unwrap_or(std::ptr::null_mut())
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::ffi::CStr;

    #[test]
    fn lifecycle_and_bypass_toggle() {
        let h = scd_dsp_create(48_000, 2);
        assert_ne!(h, 0);
        assert_eq!(scd_dsp_is_bypassed(h), 1);

        let gains = [6.0; EQ_BANDS];
        unsafe { scd_dsp_set_eq(h, 1, gains.as_ptr(), 0, 0.0) };
        assert_eq!(scd_dsp_is_bypassed(h), 0);

        scd_dsp_set_fx(h, 1, 0.35, 0.5, 0.55, 1, 0.15, 4.0);
        assert_eq!(scd_dsp_is_bypassed(h), 0);

        let mut samples = vec![0.25f32; 256];
        samples[0] = f32::NAN;
        samples[1] = f32::INFINITY;
        let rc = unsafe { scd_dsp_process_interleaved_f32(h, samples.as_mut_ptr(), 128, 2) };
        assert_eq!(rc, 0);
        assert!(samples.iter().all(|s| s.is_finite()));

        let mut pcm16 = vec![12_000i16; 128];
        let rc16 = unsafe { scd_dsp_process_interleaved_i16(h, pcm16.as_mut_ptr(), 64, 2) };
        assert_eq!(rc16, 0);
        assert!(pcm16.iter().any(|&s| s != 0));

        let mut left = vec![0.3f32; 64];
        let mut right = vec![-0.3f32; 64];
        let planes = [left.as_mut_ptr(), right.as_mut_ptr()];
        let rcp = unsafe { scd_dsp_process_planar_f32(h, planes.as_ptr(), 64, 2) };
        assert_eq!(rcp, 0);
        assert!(left.iter().all(|s| s.is_finite()));
        assert!(right.iter().all(|s| s.is_finite()));

        let stats_ptr = scd_dsp_stats_json(h);
        assert!(!stats_ptr.is_null());
        let stats = unsafe { CStr::from_ptr(stats_ptr) }
            .to_string_lossy()
            .into_owned();
        unsafe { crate::scd_core_free(stats_ptr) };
        assert!(stats.starts_with('{'));

        let trace_ptr = scd_dsp_trace_json(h);
        assert!(!trace_ptr.is_null());
        let trace = unsafe { CStr::from_ptr(trace_ptr) }
            .to_string_lossy()
            .into_owned();
        unsafe { crate::scd_core_free(trace_ptr) };
        assert!(trace.starts_with('['));

        scd_dsp_reset(h);
        scd_dsp_destroy(h);
        assert_eq!(scd_dsp_is_bypassed(h), 1);
    }
}
