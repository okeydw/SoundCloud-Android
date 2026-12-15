use jni::JNIEnv;
use jni::objects::{JObject, JString};
use jni::sys::{jlong, jstring};
use std::ffi::{CStr, CString, c_char};

fn call(
    mut env: JNIEnv,
    input: JString,
    operation: unsafe extern "C" fn(*const c_char) -> *mut c_char,
) -> jstring {
    let Ok(input) = env.get_string(&input) else {
        return std::ptr::null_mut();
    };
    let input: String = input.into();
    let Ok(input) = CString::new(input) else {
        return std::ptr::null_mut();
    };
    let output = unsafe { operation(input.as_ptr()) };
    if output.is_null() {
        return std::ptr::null_mut();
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
    call(env, input, super::scd_core_init)
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeExecute(
    env: JNIEnv,
    _: JObject,
    input: JString,
) -> jstring {
    call(env, input, super::scd_core_execute)
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeCache(
    env: JNIEnv,
    _: JObject,
    input: JString,
) -> jstring {
    call(env, input, super::scd_core_cache)
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativePrepare(
    _: JNIEnv,
    _: JObject,
) -> jlong {
    super::scd_core_prepare() as jlong
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_scd_android_NativeCoreBindings_nativeCancel(
    _: JNIEnv,
    _: JObject,
    id: jlong,
) {
    super::scd_core_cancel(id as u64);
}
