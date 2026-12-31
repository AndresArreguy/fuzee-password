use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jstring};

/// `static native String generate(String word, int len, boolean symbols)`
#[unsafe(no_mangle)]
pub extern "system" fn Java_app_fuzee_MainActivity_generate(
    mut env: JNIEnv,
    _class: JClass,
    word: JString,
    len: jint,
    symbols: jboolean,
) -> jstring {
    let Ok(word) = env.get_string(&word).map(String::from) else {
        return std::ptr::null_mut();
    };
    let len = usize::try_from(len).unwrap_or(0);
    let json = crate::generate(&word, len, symbols != 0).to_json();
    env.new_string(json).map_or(std::ptr::null_mut(), JString::into_raw)
}

/// `static native boolean isNewer(String candidate, String installed)`
#[unsafe(no_mangle)]
pub extern "system" fn Java_app_fuzee_MainActivity_isNewer(
    mut env: JNIEnv,
    _class: JClass,
    candidate: JString,
    installed: JString,
) -> jboolean {
    let mut text = |s: &JString| env.get_string(s).map(String::from);
    match (text(&candidate), text(&installed)) {
        (Ok(candidate), Ok(installed)) => crate::is_newer(&candidate, &installed).into(),
        _ => 0,
    }
}
