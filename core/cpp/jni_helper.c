#include "jni_helper.h"

#include <malloc.h>
#include <string.h>

static JavaVM *global_vm;

static jclass c_string;
static jstring s_utf8;
static jmethodID m_new_string;
static jmethodID m_get_bytes;

int initialize_jni(JavaVM *vm, JNIEnv *env) {
    global_vm = vm;

    jclass string_class = find_class("java/lang/String");
    if (string_class == NULL) {
        return 0;
    }
    c_string = (jclass) new_global(string_class);
    s_utf8 = (jstring) new_global((*env)->NewStringUTF(env, "UTF-8"));
    if (c_string == NULL || s_utf8 == NULL) {
        return 0;
    }
    m_new_string = find_method(c_string, "<init>", "([BLjava/lang/String;)V");
    m_get_bytes = find_method(c_string, "getBytes", "(Ljava/lang/String;)[B");
    if (m_new_string == NULL || m_get_bytes == NULL) {
        return 0;
    }
    return 1;
}

static JavaVM *global_java_vm() {
    return global_vm;
}

static char *empty_string() {
    char *content = (char *) malloc(1);

    if (content != NULL) {
        content[0] = 0;
    }

    return content;
}

char *jni_get_string(JNIEnv *env, jstring str) {
    if (str == NULL) {
        return empty_string();
    }

    jbyteArray array = (*env)->CallObjectMethod(env, str, m_get_bytes, s_utf8);

    if (array == NULL) {
        jni_catch_exception(env);
        return empty_string();
    }

    int length = (*env)->GetArrayLength(env, array);

    char *content = (char *) malloc(length + 1);

    if (content == NULL) {
        return NULL;
    }

    (*env)->GetByteArrayRegion(env, array, 0, length, (jbyte *) content);

    content[length] = 0;

    return content;
}

jstring jni_new_string(JNIEnv *env, const char *str) {
    if (str == NULL) {
        str = "";
    }

    int length = strlen(str);
    jbyteArray array = (*env)->NewByteArray(env, length);

    if (array == NULL) {
        return NULL;
    }

    (*env)->SetByteArrayRegion(env, array, 0, length, (const jbyte *) str);

    return (jstring) (*env)->NewObject(env, c_string, m_new_string, array, s_utf8);
}

int jni_catch_exception(JNIEnv *env) {
    int result = (*env)->ExceptionCheck(env);

    if (result) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
    }

    return result;
}

void jni_attach_thread(struct _scoped_jni *jni) {
    JavaVM *vm = global_java_vm();

    jni->env = NULL;
    jni->require_release = 0;
    jni->frame_pushed = 0;

    if (vm == NULL) {
        return;
    }

    if ((*vm)->GetEnv(vm, (void **) &jni->env, JNI_VERSION_1_6) == JNI_OK) {
        jni->require_release = 0;
    } else {
        // attach 失败不 abort：env 留空，调用方判空后返回默认值，
        // 一次回调失败不该把整个进程带走
        if ((*vm)->AttachCurrentThread(vm, &jni->env, NULL) != JNI_OK) {
            __android_log_write(ANDROID_LOG_ERROR, "Lucky", "AttachCurrentThread failed");
            jni->env = NULL;
            return;
        }

        jni->require_release = 1;
    }

    // 回调只返回 int/void，local ref 不需要逃逸；用 frame 统一回收，
    // 避免已 attach 线程上 local ref 累积撞 ART 上限
    if ((*jni->env)->PushLocalFrame(jni->env, 16) != JNI_OK) {
        __android_log_write(ANDROID_LOG_ERROR, "Lucky", "PushLocalFrame failed");
        jni_catch_exception(jni->env);
        jni->env = NULL;
        return;
    }
    jni->frame_pushed = 1;
}

void jni_detach_thread(struct _scoped_jni *jni) {
    JavaVM *vm = global_java_vm();

    if (jni->env != NULL && jni->frame_pushed) {
        (*jni->env)->PopLocalFrame(jni->env, NULL);
    }

    if (jni->require_release && vm != NULL) {
        (*vm)->DetachCurrentThread(vm);
    }
}

void release_string(char **str) {
    free(*str);
}
