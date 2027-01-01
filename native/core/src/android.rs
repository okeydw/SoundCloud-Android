use jni::JNIEnv;
use jni::objects::{JByteBuffer, JDoubleArray, JObject, JString};
use jni::sys::{jboolean, jdouble, jfloat, jint, jlong, jstring};
use std::ffi::{CStr, CString, c_char};
use std::panic::{AssertUnwindSafe, catch_unwind};

fn error_string(env: &mut JNIEnv, message: &str) -> jstring {
    env.new_string(message)
        .map_or(std::ptr::null_mut(), |s| s.into_raw())
}

fn call(
    mut env: JNIEnv,
    input: JString,
    operation: unsafe extern "C" fn(*const c_char) -> *mut c_char,
) -> jstring {
    let Ok(input) = env.get_string(&input) else {
        let _ = env.exception_clear();
        return error_string(&mut env, "{\"error\":\"invalid JNI input\"}");
    };
    let input: String = input.into();
    let Ok(input) = CString::new(input) else {
        return error_string(&mut env, "{\"error\":\"invalid NUL byte in input\"}");
    };
    let output = unsafe { operation(input.as_ptr()) };
    if output.is_null() {
        return error_string(&mut env, "{\"error\":\"null core output\"}");
    }
    let result = env.new_string(unsafe { CStr::from_ptr(output) }.to_string_lossy());
    unsafe { super::scd_core_free(output) };
    result.map_or(std::ptr::null_mut(), |s| s.into_raw())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeInit(
    env: JNIEnv,
    _: JObject,
    input: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| call(env, input, super::scd_core_init)))
        .unwrap_or(std::ptr::null_mut())
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeExecute(
    env: JNIEnv,
    _: JObject,
    input: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| call(env, input, super::scd_core_execute)))
        .unwrap_or(std::ptr::null_mut())
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeCache(
    env: JNIEnv,
    _: JObject,
    input: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| call(env, input, super::scd_core_cache)))
        .unwrap_or(std::ptr::null_mut())
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativePrepare(
    _: JNIEnv,
    _: JObject,
) -> jlong {
    catch_unwind(|| super::scd_core_prepare() as jlong).unwrap_or(0)
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeCancel(
    _: JNIEnv,
    _: JObject,
    id: jlong,
) {
    let _ = catch_unwind(|| super::scd_core_cancel(id as u64));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspCreate(
    _: JNIEnv,
    _: JObject,
    sample_rate: jint,
    channels: jint,
) -> jlong {
    if sample_rate <= 0 || channels <= 0 || channels > 8 {
        return 0;
    }
    catch_unwind(|| super::dsp::scd_dsp_create(sample_rate as u32, channels as u16) as jlong)
        .unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspDestroy(
    _: JNIEnv,
    _: JObject,
    handle: jlong,
) {
    let _ = catch_unwind(|| super::dsp::scd_dsp_destroy(handle as u64));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspReset(
    _: JNIEnv,
    _: JObject,
    handle: jlong,
) {
    let _ = catch_unwind(|| super::dsp::scd_dsp_reset(handle as u64));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspIsBypassed(
    _: JNIEnv,
    _: JObject,
    handle: jlong,
) -> jboolean {
    catch_unwind(|| super::dsp::scd_dsp_is_bypassed(handle as u64)).unwrap_or(1)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspSetEq(
    env: JNIEnv,
    _: JObject,
    handle: jlong,
    enabled: jboolean,
    gains: JDoubleArray,
    has_preamp: jboolean,
    preamp: jdouble,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        let mut buf = [0.0f64; 10];
        if env.get_double_array_region(&gains, 0, &mut buf).is_err() {
            return;
        }
        unsafe {
            super::dsp::scd_dsp_set_eq(handle as u64, enabled, buf.as_ptr(), has_preamp, preamp);
        }
    }));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspSetFx(
    _: JNIEnv,
    _: JObject,
    handle: jlong,
    premium: jboolean,
    reverb: jfloat,
    room: jfloat,
    warmth: jfloat,
    eight_d: jboolean,
    eight_d_hz: jfloat,
    bass_db: jfloat,
) {
    let _ = catch_unwind(|| {
        super::dsp::scd_dsp_set_fx(
            handle as u64,
            premium,
            reverb,
            room,
            warmth,
            eight_d,
            eight_d_hz,
            bass_db,
        );
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspSetGain(
    _: JNIEnv,
    _: JObject,
    handle: jlong,
    gain: jfloat,
) {
    let _ = catch_unwind(|| super::dsp::scd_dsp_set_gain(handle as u64, gain));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspProcessFloatBuffer(
    env: JNIEnv,
    _: JObject,
    handle: jlong,
    buffer: JByteBuffer,
    offset_bytes: jint,
    frames: jint,
    channels: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        if offset_bytes < 0 || frames < 0 || channels <= 0 || channels > 8 {
            return -1;
        }
        let Ok(base) = env.get_direct_buffer_address(&buffer) else {
            return -1;
        };
        let Ok(capacity) = env.get_direct_buffer_capacity(&buffer) else {
            return -1;
        };
        let Some(byte_len) = (frames as usize)
            .checked_mul(channels as usize)
            .and_then(|n| n.checked_mul(std::mem::size_of::<f32>()))
        else {
            return -2;
        };
        let Some(end) = (offset_bytes as usize).checked_add(byte_len) else {
            return -2;
        };
        if end > capacity {
            return -2;
        }
        let ptr = unsafe { base.add(offset_bytes as usize) as *mut f32 };
        unsafe {
            super::dsp::scd_dsp_process_interleaved_f32(
                handle as u64,
                ptr,
                frames as u32,
                channels as u16,
            )
        }
    }))
    .unwrap_or(-6)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspProcessShortBuffer(
    env: JNIEnv,
    _: JObject,
    handle: jlong,
    buffer: JByteBuffer,
    offset_bytes: jint,
    frames: jint,
    channels: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        if offset_bytes < 0 || frames < 0 || channels <= 0 || channels > 8 {
            return -1;
        }
        let Ok(base) = env.get_direct_buffer_address(&buffer) else {
            return -1;
        };
        let Ok(capacity) = env.get_direct_buffer_capacity(&buffer) else {
            return -1;
        };
        let Some(byte_len) = (frames as usize)
            .checked_mul(channels as usize)
            .and_then(|n| n.checked_mul(std::mem::size_of::<i16>()))
        else {
            return -2;
        };
        let Some(end) = (offset_bytes as usize).checked_add(byte_len) else {
            return -2;
        };
        if end > capacity {
            return -2;
        }
        let ptr = unsafe { base.add(offset_bytes as usize) as *mut i16 };
        unsafe {
            super::dsp::scd_dsp_process_interleaved_i16(
                handle as u64,
                ptr,
                frames as u32,
                channels as u16,
            )
        }
    }))
    .unwrap_or(-6)
}

fn take_c_string(env: JNIEnv, output: *mut c_char) -> jstring {
    if output.is_null() {
        return std::ptr::null_mut();
    }
    let result = env.new_string(unsafe { CStr::from_ptr(output) }.to_string_lossy());
    unsafe { super::scd_core_free(output) };
    result.map_or(std::ptr::null_mut(), |s| s.into_raw())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspStatsJson(
    env: JNIEnv,
    _: JObject,
    handle: jlong,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        take_c_string(env, super::dsp::scd_dsp_stats_json(handle as u64))
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeDspTraceJson(
    env: JNIEnv,
    _: JObject,
    handle: jlong,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        take_c_string(env, super::dsp::scd_dsp_trace_json(handle as u64))
    }))
    .unwrap_or(std::ptr::null_mut())
}
