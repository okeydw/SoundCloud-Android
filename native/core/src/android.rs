use jni::JNIEnv;
use jni::objects::{JObject, JString};
use jni::sys::{jlong, jstring};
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
