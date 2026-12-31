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
