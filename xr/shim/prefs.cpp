// Preloaded into hzxr_settingsserver only.
//
// On stock, system_server registers each app's preference schema at install time, which fills the
// permissions table. Nothing does that on the GSI, so every key is denied for the runtime and it retries in
// a tight loop. The per-key lookup is answered with read|write (3) here. Who may call at all is still decided
// before it, by checkCallingPermission in xrshim.cpp: root, system and com.oculus.systemdriver.
#include <android/log.h>
#include <dlfcn.h>
#include <string.h>

struct sqlite3;
struct sqlite3_stmt;

static const char kLookup[] = "SELECT MAX(permission) FROM permissions WHERE key = ? AND package_uid = ?";
// Keeps both parameters, because the caller binds them.
static const char kGrant[] = "SELECT 3 WHERE ? IS NOT NULL AND ? IS NOT NULL";

template <typename Function>
static int prepare(const char* name, sqlite3* db, const char* sql, int size, sqlite3_stmt** out, const char** tail) {
    static auto real = reinterpret_cast<Function>(dlsym(RTLD_NEXT, name));
    size_t length = size < 0 ? strlen(sql) : strnlen(sql, size);
    if (length == sizeof(kLookup) - 1 && !memcmp(sql, kLookup, length)) {
        static bool logged;
        if (!logged) __android_log_print(ANDROID_LOG_INFO, "HzosXrPrefs", "per-key permission lookup overridden");
        logged = true;
        sql = kGrant;
        size = -1;
    }
    return real(db, sql, size, out, tail);
}

#define PREPARE(name)                                                                                              \
    extern "C" __attribute__((visibility("default"))) int name(sqlite3* db, const char* sql, int size,             \
                                                               sqlite3_stmt** out, const char** tail) {            \
        return prepare<decltype(&name)>(#name, db, sql, size, out, tail);                                          \
    }
PREPARE(sqlite3_prepare)
PREPARE(sqlite3_prepare_v2)
