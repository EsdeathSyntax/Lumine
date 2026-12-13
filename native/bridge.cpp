#include <jni.h>
#include <lua.h>
#include <lualib.h>
#include <luacode.h>
#include <chrono>
#include <cstdlib>
#include <cstdint>
#include <string>
#include <vector>
#include <memory>

using Clock = std::chrono::steady_clock;
struct Runtime {
    lua_State* root = nullptr;
    lua_State* thread = nullptr;
    jobject bridge = nullptr;
    jmethodID invoke = nullptr;
    JNIEnv* env = nullptr;
    size_t used = 0, limit = 0;
    int timeoutMs = 50, dispatcher = 0;
    Clock::time_point deadline;
    bool timedOut = false;
    std::string input, name, phase;
    std::vector<std::string> fields;
};
static Runtime* runtime(lua_State* L) {
    return static_cast<Runtime*>(lua_callbacks(L)->userdata);
}
static void* allocate(void* ud, void* ptr, size_t oldSize, size_t size) {
    auto* r = static_cast<Runtime*>(ud);
    size_t old = ptr ? oldSize : 0;
    if (size == 0) {
        free(ptr);
        r->used -= old;
        return nullptr;
    }
    if (size > old && size - old > r->limit - r->used) return nullptr;
    void* out = realloc(ptr, size);
    if (out) r->used = r->used - old + size;
    return out;
}
static void interrupt(lua_State* L, int gc) {
    if (gc >= 0) return;
    Runtime* r = runtime(L);
    if (r->timedOut || Clock::now() >= r->deadline) {
        r->timedOut = true;
        luaL_error(L, "Luau execution deadline exceeded");
    }
}
static void resetDeadline(Runtime* r) {
    r->timedOut = false;
    r->deadline = Clock::now() + std::chrono::milliseconds(r->timeoutMs);
}
static std::string readBytes(JNIEnv* e, jbyteArray a) {
    if (!a) return {};
    jsize n = e->GetArrayLength(a);
    std::string result(static_cast<size_t>(n), '\0');
    if (n) e->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(result.data()));
    return result;
}
static jbyteArray bytes(JNIEnv* e, const char* p, size_t n) {
    jbyteArray a = e->NewByteArray(static_cast<jsize>(n));
    if (a && n) e->SetByteArrayRegion(a, 0, static_cast<jsize>(n), reinterpret_cast<const jbyte*>(p));
    return a;
}
static jbyteArray bytes(JNIEnv* e, const std::string& s) { return bytes(e, s.data(), s.size()); }
static std::string errorAtTop(lua_State* L) {
    size_t n = 0;
    const char* p = lua_tolstring(L, -1, &n);
    return p ? std::string(p, n) : "Luau raised a non-string error";
}
static void compile(lua_State* L, const char* name, const char* source, size_t n) {
    if (n > 1024 * 1024 * 16) luaL_error(L, "Source exceeds 16MiB");
    size_t size = 0;
    std::unique_ptr<char, decltype(&free)> bytecode(luau_compile(source, n, nullptr, &size), &free);
    if (!bytecode) luaL_error(L, "Luau compiler allocation failed");
    int status = luau_load(L, name, bytecode.get(), size, 0);
    if (status != 0) lua_error(L);
}
static int compileModule(lua_State* L) {
    size_t n;
    const char* source = luaL_checklstring(L, 2, &n);
    const char* name = luaL_checkstring(L, 1);
    compile(L, name, source, n);
    return 1;
}
static int hostCall(lua_State* L) {
    Runtime* r = runtime(L);
    JNIEnv* e = r->env;
    int count = lua_gettop(L);
    if (count < 1 || count > 17) luaL_error(L, "Invalid host argument count");
    for (int i = 1; i <= count; ++i) {
        if (lua_type(L, i) != LUA_TSTRING) luaL_error(L, "Host arguments must be strings");
        size_t length;
        lua_tolstring(L, i, &length);
        if (length > 256 * 1024) luaL_error(L, "Host argument exceeds 256 KiB");
    }
    size_t n;
    const char* op = lua_tolstring(L, 1, &n);
    if (e->PushLocalFrame(32) < 0) {
        e->ExceptionClear();
        luaL_error(L, "JNI local frame allocation failed");
    }
    jbyteArray operation = bytes(e, op, n);
    jclass byteArrayClass = e->FindClass("[B");
    jobjectArray args = byteArrayClass ? e->NewObjectArray(count - 1, byteArrayClass, nullptr) : nullptr;
    for (int i = 2; args && !e->ExceptionCheck() && i <= count; ++i) {
        const char* arg = lua_tolstring(L, i, &n);
        jbyteArray a = bytes(e, arg, n);
        if (a) e->SetObjectArrayElement(args, i - 2, a);
        if (a) e->DeleteLocalRef(a);
    }
    jbyteArray result = nullptr;
    if (operation && args && !e->ExceptionCheck())
        result = static_cast<jbyteArray>(e->CallObjectMethod(r->bridge, r->invoke, operation, args));
    bool failed = e->ExceptionCheck() || !result;
    std::string response;
    if (!failed) response = readBytes(e, result);
    if (e->ExceptionCheck()) {
        e->ExceptionDescribe();
        e->ExceptionClear();
        failed = true;
    }
    e->PopLocalFrame(nullptr);
    if (failed || response.empty()) luaL_error(L, "Java host invocation failed");
    lua_pushlstring(L, response.data() + 1, response.size() - 1);
    if (response[0] != 0) lua_error(L);
    return 1;
}
static int initialize(lua_State* L) {
    auto* r = runtime(L);
    luaL_openlibs(L);
    for (const char* name : {"getfenv", "setfenv", "loadstring"}) {
        lua_pushnil(L);
        lua_setglobal(L, name);
    }
    compile(L, "@lumine/runtime", r->input.data(), r->input.size());
    lua_pushcfunction(L, hostCall, "hostCall");
    lua_pushcfunction(L, compileModule, "compileModule");
    lua_pushlstring(L, r->phase.data(), r->phase.size());
    lua_call(L, 3, 1);
    r->dispatcher = lua_ref(L, -1);
    lua_pop(L, 1);
    luaL_sandbox(L);
    r->thread = lua_newthread(L);
    lua_ref(L, -1);
    lua_pop(L, 1);
    luaL_sandboxthread(r->thread);
    lua_setsafeenv(r->thread, LUA_GLOBALSINDEX, false);
    return 0;
}
static int executeScript(lua_State* L) {
    auto* r = runtime(L);
    compile(L, r->name.c_str(), r->input.data(), r->input.size());
    lua_call(L, 0, 0);
    return 0;
}
static int emitEvent(lua_State* L) {
    auto* r = runtime(L);
    lua_getref(L, r->dispatcher);
    lua_pushlstring(L, r->name.data(), r->name.size());
    lua_createtable(L, 0, static_cast<int>(r->fields.size() / 2));
    for (size_t i = 0; i + 1 < r->fields.size(); i += 2) {
        lua_pushlstring(L, r->fields[i].data(), r->fields[i].size());
        lua_pushlstring(L, r->fields[i + 1].data(), r->fields[i + 1].size());
        lua_rawset(L, -3);
    }
    lua_call(L, 2, 0);
    return 0;
}
static jbyteArray protectedCall(JNIEnv* e, Runtime* r, lua_State* L, lua_CFunction fn) {
    resetDeadline(r);
    r->env = e;
    jbyteArray result = nullptr;
    try {
        lua_pushcfunction(L, fn, "Lumine");
        int status = lua_pcall(L, 0, 0, 0);
        if (r->timedOut) result = bytes(e, std::string("Luau execution deadline exceeded"));
        else if (status != 0) result = bytes(e, errorAtTop(L));
    } catch (...) {
        result = bytes(e, std::string("Native Luau operation failed (possibly out of memory)"));
    }
    lua_settop(L, 0);
    return result;
}
static void release(JNIEnv* e, Runtime* r) {
    if (!r) return;
    if (r->root) lua_close(r->root);
    if (r->bridge) e->DeleteGlobalRef(r->bridge);
    delete r;
}
extern "C" JNIEXPORT jlong JNICALL Java_com_lumine_runtime_VM_create
  (JNIEnv* e, jclass, jobject bridge, jbyteArray runtime, jbyteArray phase, jlong limit, jint timeout) {
    auto* r = new Runtime();
    r->limit = static_cast<size_t>(limit);
    r->timeoutMs = timeout;
    r->bridge = e->NewGlobalRef(bridge);
    jclass cls = e->GetObjectClass(bridge);
    r->invoke = e->GetMethodID(cls, "invokeHost", "([B[[B)[B");
    e->DeleteLocalRef(cls);
    if (!r->bridge || !r->invoke || e->ExceptionCheck()) {
        release(e, r);
        return 0;
    }
    r->input = readBytes(e, runtime);
    r->phase = readBytes(e, phase);
    r->root = lua_newstate(allocate, r);
    if (!r->root) { release(e, r); return 0; }
    lua_callbacks(r->root)->userdata = r;
    lua_callbacks(r->root)->interrupt = interrupt;
    jbyteArray error = protectedCall(e, r, r->root, initialize);
    if (error) {
        std::string message = readBytes(e, error);
        e->DeleteLocalRef(error);
        release(e, r);
        jclass type = e->FindClass("java/lang/IllegalStateException");
        if (type) e->ThrowNew(type, message.c_str());
        return 0;
    }
    r->input.clear();
    return static_cast<jlong>(reinterpret_cast<intptr_t>(r));
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_lumine_runtime_VM_execute
  (JNIEnv* e, jclass, jlong handle, jbyteArray name, jbyteArray source) {
    auto* r = reinterpret_cast<Runtime*>(static_cast<intptr_t>(handle));
    r->name = readBytes(e, name);
    r->input = readBytes(e, source);
    auto result = protectedCall(e, r, r->thread, executeScript);
    r->input.clear();
    return result;
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_lumine_runtime_VM_dispatch
  (JNIEnv* e, jclass, jlong handle, jbyteArray event, jobjectArray fields) {
    auto* r = reinterpret_cast<Runtime*>(static_cast<intptr_t>(handle));
    r->name = readBytes(e, event);
    r->fields.clear();
    for (jsize i = 0; i < e->GetArrayLength(fields); ++i) {
        auto a = static_cast<jbyteArray>(e->GetObjectArrayElement(fields, i));
        r->fields.push_back(readBytes(e, a));
        e->DeleteLocalRef(a);
    }
    auto result = protectedCall(e, r, r->thread, emitEvent);
    r->fields.clear();
    return result;
}
extern "C" JNIEXPORT void JNICALL Java_com_lumine_runtime_VM_destroy
  (JNIEnv* e, jclass, jlong handle) {
    release(e, reinterpret_cast<Runtime*>(static_cast<intptr_t>(handle)));
}
