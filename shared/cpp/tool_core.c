#if !defined(_WIN32) && !defined(_POSIX_C_SOURCE)
#define _POSIX_C_SOURCE 200809L
#endif
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "quickjs.h"
#include "tool_core.h"
#include "tool_wasm.h"

#define MAX_CALLS 64
#define MAX_MESSAGE (4 << 20)
#define MAX_NAME 64

typedef struct {
    int id;
    int64_t due_ms;
    int64_t interval_ms;
    int active;
    int cleared;
    JSValue fn;
    JSValue* args;
    int argc;
} Timer;

typedef struct {
    const ToolHost* host;
    const char* const* names;
    int count;
    uint64_t flags;
    int flag_intrinsics;
    int flag_modules;
    int flag_async;
    int flag_no_freeze;
    int flag_unlimited;
    int flag_wasm_relaxed;
    int flag_wasi;
    int unlimited_ticks_between;
    int unlimited_ticks_total;
    int unlimited_ms;
    int unlimited_wasm_fuel;
    int64_t ticks_left;
    int64_t ticks_total;
    int64_t ticks_between;
    int64_t ms_between;
    int64_t deadline;
    int64_t wasm_fuel;
    int wasm_modules;
    ToolWasmLimits wasm;
    ToolWasmOptions wasm_opts;
    Timer* timers;
    int timer_count;
    int timer_cap;
    int next_timer_id;
    int why;
} Run;

enum { WHY_NONE, WHY_STOPPED, WHY_TICKS, WHY_TIME, WHY_TOTAL };

typedef struct Block {
    struct Block* prev;
    struct Block* next;
    size_t size;
    size_t pad;
} Block;

typedef struct {
    Block head;
    size_t used;
    size_t limit;
    size_t churn;
    Run* run;
} Heap;

static int overdue(Run* run);

static void* heap_malloc(void* opaque, size_t size) {
    Heap* heap = opaque;
    if (heap->limit != SIZE_MAX && (size > heap->limit || heap->used + size > heap->limit)) return NULL;
    if ((heap->churn += size + 64) > (1 << 20)) {
        heap->churn = 0;
        if (heap->run && overdue(heap->run)) return NULL;
    }
    Block* b = malloc(sizeof(Block) + size);
    if (!b) return NULL;
    b->size = size;
    b->prev = &heap->head;
    b->next = heap->head.next;
    heap->head.next->prev = b;
    heap->head.next = b;
    heap->used += size;
    return b + 1;
}

static void* heap_calloc(void* opaque, size_t count, size_t size) {
    if (size && count > SIZE_MAX / size) return NULL;
    void* p = heap_malloc(opaque, count * size);
    if (p) memset(p, 0, count * size);
    return p;
}

static void heap_free(void* opaque, void* ptr) {
    if (!ptr) return;
    Heap* heap = opaque;
    Block* b = (Block*)ptr - 1;
    b->prev->next = b->next;
    b->next->prev = b->prev;
    heap->used -= b->size;
    free(b);
}

static void* heap_realloc(void* opaque, void* ptr, size_t size) {
    if (!ptr) return heap_malloc(opaque, size);
    if (!size) { heap_free(opaque, ptr); return NULL; }
    Block* b = (Block*)ptr - 1;
    size_t old = b->size;
    void* fresh = heap_malloc(opaque, size);
    if (!fresh) return NULL;
    memcpy(fresh, ptr, old < size ? old : size);
    heap_free(opaque, ptr);
    return fresh;
}

static size_t heap_usable(const void* ptr) {
    return ptr ? ((const Block*)ptr - 1)->size : 0;
}

static const JSMallocFunctions heap_functions = { heap_calloc, heap_malloc, heap_free, heap_realloc, heap_usable };

static void heap_release(Heap* heap) {
    Block* b = heap->head.next;
    while (b != &heap->head) {
        Block* next = b->next;
        free(b);
        b = next;
    }
    heap->head.next = heap->head.prev = &heap->head;
    heap->used = 0;
}

static int64_t now_ms(void) {
    struct timespec t;
#ifdef _WIN32
    timespec_get(&t, TIME_UTC);
#else
    clock_gettime(CLOCK_MONOTONIC, &t);
#endif
    return (int64_t)t.tv_sec * 1000 + t.tv_nsec / 1000000;
}

static void sleep_ms(int64_t ms) {
    if (ms <= 0) return;
    struct timespec req;
    req.tv_sec = (time_t)(ms / 1000);
    req.tv_nsec = (long)((ms % 1000) * 1000000L);
    nanosleep(&req, NULL);
}

static void restart_clock(Run* run) {
    run->ticks_left = run->ticks_between;
    run->deadline = run->unlimited_ms ? INT64_MAX : (now_ms() + run->ms_between);
}

static int host_stopped(void* opaque) {
    Run* run = opaque;
    return run->host->stopped && run->host->stopped(run->host->opaque);
}

static char* host_exchange(void* opaque, int kind, const char* data, size_t length, size_t* answer_length) {
    Run* run = opaque;
    if (!run->host->call || run->why != WHY_NONE) return NULL;
    char* answer = run->host->call(run->host->opaque, kind, data, length, answer_length);
    restart_clock(run);
    if (host_stopped(run)) {
        free(answer);
        run->why = WHY_STOPPED;
        return NULL;
    }
    return answer;
}

static void host_print(void* opaque, const char* text, size_t length) {
    Run* run = opaque;
    if (run->host->print) run->host->print(run->host->opaque, text, length);
}

static int overdue(Run* run) {
    if (run->why != WHY_NONE) return 1;
    if (host_stopped(run)) run->why = WHY_STOPPED;
    else if (!run->unlimited_ms && now_ms() > run->deadline) run->why = WHY_TIME;
    return run->why != WHY_NONE;
}

static int interrupt(JSContext* ctx, void* opaque) {
    (void)ctx;
    Run* run = opaque;
    if (run->why != WHY_NONE) return 1;
    if (!run->unlimited_ticks_total && --run->ticks_total <= 0) run->why = WHY_TOTAL;
    else if (!run->unlimited_wasm_fuel && run->wasm_fuel <= 0) run->why = WHY_TOTAL;
    else if (!run->unlimited_ticks_between && --run->ticks_left <= 0) run->why = WHY_TICKS;
    return overdue(run);
}

static JSValue call_host(JSContext* ctx, JSValueConst self, int argc, JSValueConst* argv, int magic) {
    (void)self;
    Run* run = JS_GetContextOpaque(ctx);
    if (magic < 0 || magic >= run->count || !run->host->call) return JS_ThrowInternalError(ctx, "unknown call");
    if (run->why == WHY_NONE && !run->unlimited_ticks_total && (run->ticks_total -= 10) <= 0) run->why = WHY_TOTAL;
    if (run->why != WHY_NONE) return JS_ThrowInternalError(ctx, "interrupted");
    JSValue list = JS_NewArray(ctx);
    if (JS_IsException(list)) return list;
    for (int i = 0; i < argc; i++) {
        if (JS_SetPropertyUint32(ctx, list, (uint32_t)i, JS_DupValue(ctx, argv[i])) < 0) {
            JS_FreeValue(ctx, list);
            return JS_EXCEPTION;
        }
    }
    JSValue json = JS_JSONStringify(ctx, list, JS_UNDEFINED, JS_UNDEFINED);
    JS_FreeValue(ctx, list);
    if (JS_IsException(json)) return json;
    if (!JS_IsString(json)) {
        JS_FreeValue(ctx, json);
        return JS_ThrowTypeError(ctx, "bad arguments");
    }
    size_t length = 0;
    const char* text = JS_ToCStringLen(ctx, &length, json);
    JS_FreeValue(ctx, json);
    if (!text) return JS_EXCEPTION;
    if (!run->flag_unlimited && length > MAX_MESSAGE) {
        JS_FreeCString(ctx, text);
        return JS_ThrowRangeError(ctx, "arguments too large");
    }
    size_t size = 0;
    char* answer = run->host->call(run->host->opaque, magic, text, length, &size);
    JS_FreeCString(ctx, text);
    if (!answer) return JS_ThrowInternalError(ctx, "the app could not answer");
    if (size < 1 || (!run->flag_unlimited && size > MAX_MESSAGE)) {
        free(answer);
        return JS_ThrowInternalError(ctx, "bad answer");
    }
    restart_clock(run);
    if (host_stopped(run)) {
        free(answer);
        run->why = WHY_STOPPED;
        return JS_ThrowInternalError(ctx, "stopped");
    }
    JSValue result;
    if (answer[0] == 'R') result = JS_ParseJSON(ctx, answer + 1, size - 1, "app");
    else {
        char* message = malloc(size);
        if (!message) {
            free(answer);
            return JS_ThrowOutOfMemory(ctx);
        }
        memcpy(message, answer + 1, size - 1);
        message[size - 1] = 0;
        result = JS_ThrowPlainError(ctx, "%s", message);
        free(message);
    }
    free(answer);
    return result;
}

static int normalize_rel_path(const char* base, const char* name, char* out, size_t out_size) {
    if (!name || !name[0] || strchr(name, '\\')) return 0;
    size_t base_dir_len = 0;
    if (name[0] == '/') {
        name++;
    } else if (base && base[0]) {
        const char* slash = strrchr(base, '/');
        if (slash) base_dir_len = (size_t)(slash - base) + 1;
    }
    size_t nlen = strlen(name);
    size_t total = base_dir_len + nlen;
    if (total == 0 || total + 1 > out_size) return 0;
    char* tmp = malloc(total + 1);
    if (!tmp) return 0;
    if (base_dir_len) memcpy(tmp, base, base_dir_len);
    memcpy(tmp + base_dir_len, name, nlen + 1);
    const char** parts = malloc((total + 1) * sizeof(const char*));
    size_t* plens = malloc((total + 1) * sizeof(size_t));
    if (!parts || !plens) {
        free(parts);
        free(plens);
        free(tmp);
        return 0;
    }
    size_t np = 0;
    const char* p = tmp;
    int ok = 1;
    while (*p) {
        while (*p == '/') p++;
        if (!*p) break;
        const char* start = p;
        while (*p && *p != '/') p++;
        size_t len = (size_t)(p - start);
        if (len == 1 && start[0] == '.') continue;
        if (len == 2 && start[0] == '.' && start[1] == '.') {
            if (np == 0) { ok = 0; break; }
            np--;
            continue;
        }
        parts[np] = start;
        plens[np] = len;
        np++;
    }
    if (!ok || np == 0) {
        free(parts);
        free(plens);
        free(tmp);
        return 0;
    }
    size_t pos = 0;
    for (size_t i = 0; i < np; i++) {
        if (i) {
            if (pos + 1 >= out_size) { ok = 0; break; }
            out[pos++] = '/';
        }
        if (pos + plens[i] >= out_size) { ok = 0; break; }
        memcpy(out + pos, parts[i], plens[i]);
        pos += plens[i];
    }
    if (ok) out[pos] = 0;
    free(parts);
    free(plens);
    free(tmp);
    return ok;
}

static int wasm_name_ok(const Run* run, const char* name, size_t length) {
    if (length < 6 || strlen(name) != length || strcmp(name + length - 5, ".wasm") != 0) return 0;
    if (run->flag_unlimited || run->flag_wasm_relaxed || run->flag_modules) {
        char norm[4096];
        return normalize_rel_path(NULL, name, norm, sizeof norm) && strlen(norm) >= 6 && strcmp(norm + strlen(norm) - 5, ".wasm") == 0;
    }
    if (length > MAX_NAME || name[0] == '.') return 0;
    for (size_t i = 0; i < length; i++) {
        char c = name[i];
        if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-')) return 0;
    }
    return 1;
}

static JSValue load_wasm(JSContext* ctx, JSValueConst self, int argc, JSValueConst* argv) {
    (void)self;
    Run* run = JS_GetContextOpaque(ctx);
    if (argc < 1 || !JS_IsString(argv[0])) return JS_ThrowTypeError(ctx, "am.wasm.load needs a file name");
    size_t length = 0;
    const char* name = JS_ToCStringLen(ctx, &length, argv[0]);
    if (!name) return JS_EXCEPTION;
    if (!wasm_name_ok(run, name, length)) {
        JS_FreeCString(ctx, name);
        return JS_ThrowTypeError(ctx, "not a .wasm file of this tool");
    }
    char norm[4096];
    const char* lookup = name;
    if (run->flag_unlimited || run->flag_wasm_relaxed || run->flag_modules) {
        if (!normalize_rel_path(NULL, name, norm, sizeof norm)) {
            JS_FreeCString(ctx, name);
            return JS_ThrowTypeError(ctx, "not a .wasm file of this tool");
        }
        lookup = norm;
    }
    const uint8_t* data = NULL;
    size_t size = 0;
    int found = run->host->file && run->host->file(run->host->opaque, lookup, &data, &size) == 0 && data;
    JS_FreeCString(ctx, name);
    if (!found) return JS_ThrowTypeError(ctx, "not a .wasm file of this tool");
    int allow_ex = run->flag_wasm_relaxed || run->flag_wasi || run->flag_unlimited;
    if (allow_ex) {
        JSValueConst imports_obj = (argc >= 2 && JS_IsObject(argv[1])) ? argv[1] : JS_UNDEFINED;
        return tool_wasm_bind_ex(ctx, data, size, &run->wasm, &run->wasm_opts, imports_obj);
    }
    return tool_wasm_bind(ctx, data, size, &run->wasm);
}

static char* mod_normalize(JSContext* ctx, const char* base_name, const char* name, void* opaque) {
    (void)opaque;
    char norm[4096];
    if (!normalize_rel_path(base_name, name, norm, sizeof norm)) {
        JS_ThrowReferenceError(ctx, "invalid module path: %s", name ? name : "");
        return NULL;
    }
    return js_strdup(ctx, norm);
}

static JSModuleDef* mod_load(JSContext* ctx, const char* module_name, void* opaque, JSValueConst attributes) {
    (void)attributes;
    Run* run = opaque;
    const uint8_t* data = NULL;
    size_t size = 0;
    int found = run->host->file && run->host->file(run->host->opaque, module_name, &data, &size) == 0 && data;
    char tried[4104];
    const char* resolved = module_name;
    if (!found && strlen(module_name) < 4096) {
        static const char* const exts[] = { ".js", ".mjs" };
        for (size_t i = 0; i < 2 && !found; i++) {
            int n = snprintf(tried, sizeof tried, "%s%s", module_name, exts[i]);
            if (n > 0 && (size_t)n < sizeof tried) {
                found = run->host->file && run->host->file(run->host->opaque, tried, &data, &size) == 0 && data;
                if (found) resolved = tried;
            }
        }
    }
    if (!found) {
        JS_ThrowReferenceError(ctx, "could not load module '%s'", module_name);
        return NULL;
    }
    char* source = malloc(size + 1);
    if (!source) {
        JS_ThrowOutOfMemory(ctx);
        return NULL;
    }
    if (size > 0) memcpy(source, data, size);
    source[size] = 0;
    JSValue val = JS_Eval(ctx, source, size, resolved, JS_EVAL_TYPE_MODULE | JS_EVAL_FLAG_COMPILE_ONLY);
    free(source);
    if (JS_IsException(val)) return NULL;
    JSModuleDef* m = JS_VALUE_GET_PTR(val);
    JSValue meta = JS_GetImportMeta(ctx, m);
    if (!JS_IsException(meta)) {
        JS_DefinePropertyValueStr(ctx, meta, "url", JS_NewString(ctx, resolved), JS_PROP_C_W_E);
        JS_DefinePropertyValueStr(ctx, meta, "main", JS_NewBool(ctx, 0), JS_PROP_C_W_E);
        JS_FreeValue(ctx, meta);
    }
    JS_FreeValue(ctx, val);
    return m;
}

static void timer_free_entry(JSContext* ctx, Timer* t) {
    if (!t->active) return;
    JS_FreeValue(ctx, t->fn);
    t->fn = JS_UNDEFINED;
    if (t->args) {
        for (int i = 0; i < t->argc; i++) JS_FreeValue(ctx, t->args[i]);
        free(t->args);
        t->args = NULL;
    }
    t->argc = 0;
    t->active = 0;
    t->cleared = 1;
}

static void timers_free_all(JSContext* ctx, Run* run) {
    if (!run->timers) return;
    for (int i = 0; i < run->timer_count; i++) timer_free_entry(ctx, &run->timers[i]);
    free(run->timers);
    run->timers = NULL;
    run->timer_count = 0;
    run->timer_cap = 0;
}

static JSValue schedule_timer(JSContext* ctx, int argc, JSValueConst* argv, int repeat) {
    Run* run = JS_GetContextOpaque(ctx);
    if (argc < 1 || !JS_IsFunction(ctx, argv[0])) return JS_ThrowTypeError(ctx, "timer needs a function");
    int64_t delay = 0;
    if (argc >= 2 && !JS_IsUndefined(argv[1])) {
        double d = 0;
        if (JS_ToFloat64(ctx, &d, argv[1]) < 0) return JS_EXCEPTION;
        if (d > 0) delay = (int64_t)d;
    }
    int slot = -1;
    for (int i = 0; i < run->timer_count; i++) {
        if (!run->timers[i].active) { slot = i; break; }
    }
    if (slot < 0) {
        if (run->timer_count >= run->timer_cap) {
            int next = run->timer_cap ? run->timer_cap * 2 : 16;
            Timer* p = realloc(run->timers, (size_t)next * sizeof(Timer));
            if (!p) return JS_ThrowOutOfMemory(ctx);
            run->timers = p;
            run->timer_cap = next;
        }
        slot = run->timer_count++;
    }
    int extra = argc > 2 ? argc - 2 : 0;
    JSValue* args = NULL;
    if (extra > 0) {
        args = malloc((size_t)extra * sizeof(JSValue));
        if (!args) return JS_ThrowOutOfMemory(ctx);
        for (int i = 0; i < extra; i++) args[i] = JS_DupValue(ctx, argv[i + 2]);
    }
    Timer* t = &run->timers[slot];
    t->id = ++run->next_timer_id;
    t->due_ms = now_ms() + delay;
    t->interval_ms = repeat ? delay : -1;
    t->active = 1;
    t->cleared = 0;
    t->fn = JS_DupValue(ctx, argv[0]);
    t->args = args;
    t->argc = extra;
    return JS_NewInt32(ctx, t->id);
}

static JSValue js_set_timeout(JSContext* ctx, JSValueConst this_val, int argc, JSValueConst* argv) {
    (void)this_val;
    return schedule_timer(ctx, argc, argv, 0);
}

static JSValue js_set_interval(JSContext* ctx, JSValueConst this_val, int argc, JSValueConst* argv) {
    (void)this_val;
    return schedule_timer(ctx, argc, argv, 1);
}

static JSValue js_clear_timer(JSContext* ctx, JSValueConst this_val, int argc, JSValueConst* argv) {
    (void)this_val;
    Run* run = JS_GetContextOpaque(ctx);
    if (argc < 1) return JS_UNDEFINED;
    int32_t id = 0;
    if (JS_ToInt32(ctx, &id, argv[0]) < 0) return JS_EXCEPTION;
    for (int i = 0; i < run->timer_count; i++) {
        if (run->timers[i].active && run->timers[i].id == id) {
            timer_free_entry(ctx, &run->timers[i]);
            break;
        }
    }
    return JS_UNDEFINED;
}

static JSValue js_queue_microtask(JSContext* ctx, JSValueConst this_val, int argc, JSValueConst* argv) {
    (void)this_val;
    if (argc < 1 || !JS_IsFunction(ctx, argv[0])) return JS_ThrowTypeError(ctx, "queueMicrotask needs a function");
    JSValue resolved = JS_NewSettledPromise(ctx, 0, JS_UNDEFINED);
    if (JS_IsException(resolved)) return resolved;
    JSValue chained = JS_PromiseThen(ctx, resolved, argv[0], JS_UNDEFINED);
    JS_FreeValue(ctx, resolved);
    if (!JS_IsException(chained)) JS_FreeValue(ctx, chained);
    else return JS_EXCEPTION;
    return JS_UNDEFINED;
}

static JSValue js_console_print(JSContext* ctx, JSValueConst this_val, int argc, JSValueConst* argv) {
    (void)this_val;
    Run* run = JS_GetContextOpaque(ctx);
    if (!run->host->print) return JS_UNDEFINED;
    for (int i = 0; i < argc; i++) {
        size_t len = 0;
        const char* s = JS_ToCStringLen(ctx, &len, argv[i]);
        if (!s) return JS_EXCEPTION;
        if (i > 0) host_print(run, " ", 1);
        host_print(run, s, len);
        JS_FreeCString(ctx, s);
    }
    return JS_UNDEFINED;
}

static int install_async_globals(JSContext* ctx) {
    JSValue global = JS_GetGlobalObject(ctx);
    int failed = 0;
    if (JS_SetPropertyStr(ctx, global, "setTimeout", JS_NewCFunction(ctx, js_set_timeout, "setTimeout", 2)) < 0) failed = 1;
    if (!failed && JS_SetPropertyStr(ctx, global, "setInterval", JS_NewCFunction(ctx, js_set_interval, "setInterval", 2)) < 0) failed = 1;
    if (!failed && JS_SetPropertyStr(ctx, global, "clearTimeout", JS_NewCFunction(ctx, js_clear_timer, "clearTimeout", 1)) < 0) failed = 1;
    if (!failed && JS_SetPropertyStr(ctx, global, "clearInterval", JS_NewCFunction(ctx, js_clear_timer, "clearInterval", 1)) < 0) failed = 1;
    if (!failed && JS_SetPropertyStr(ctx, global, "queueMicrotask", JS_NewCFunction(ctx, js_queue_microtask, "queueMicrotask", 1)) < 0) failed = 1;
    JS_FreeValue(ctx, global);
    return failed ? -1 : 0;
}

static int install_console(JSContext* ctx) {
    JSValue global = JS_GetGlobalObject(ctx);
    JSValue existing = JS_GetPropertyStr(ctx, global, "console");
    if (!JS_IsUndefined(existing)) {
        JS_FreeValue(ctx, existing);
        JS_FreeValue(ctx, global);
        return 0;
    }
    JSValue con = JS_NewObject(ctx);
    int failed = JS_IsException(con);
    static const char* const methods[] = { "log", "info", "warn", "error", "debug" };
    for (size_t i = 0; i < sizeof methods / sizeof *methods && !failed; i++) {
        if (JS_SetPropertyStr(ctx, con, methods[i], JS_NewCFunction(ctx, js_console_print, methods[i], 1)) < 0) failed = 1;
    }
    if (!failed && JS_SetPropertyStr(ctx, global, "console", con) < 0) failed = 1;
    else if (failed) JS_FreeValue(ctx, con);
    JS_FreeValue(ctx, global);
    return failed ? -1 : 0;
}

static int pump_async(JSContext* ctx, Run* run, JSValueConst watch_promise) {
    JSRuntime* rt = JS_GetRuntime(ctx);
    while (run->why == WHY_NONE) {
        JSContext* jctx = NULL;
        for (;;) {
            int rc = JS_ExecutePendingJob(rt, &jctx);
            if (rc < 0) return -1;
            if (rc == 0) break;
            if (overdue(run)) return -1;
        }
        if (!JS_IsUndefined(watch_promise) && JS_IsPromise(watch_promise)) {
            if (JS_PromiseState(ctx, watch_promise) != JS_PROMISE_PENDING) break;
        }
        int best = -1;
        int64_t best_due = INT64_MAX;
        for (int i = 0; i < run->timer_count; i++) {
            if (run->timers[i].active && !run->timers[i].cleared && run->timers[i].due_ms < best_due) {
                best = i;
                best_due = run->timers[i].due_ms;
            }
        }
        if (best < 0) break;
        int64_t now = now_ms();
        if (best_due > now) {
            int64_t wait = best_due - now;
            if (wait > 20) wait = 20;
            sleep_ms(wait);
            if (overdue(run)) return -1;
            continue;
        }
        int id = run->timers[best].id;
        int repeat = run->timers[best].interval_ms >= 0;
        int64_t interval = run->timers[best].interval_ms;
        JSValue fn = JS_DupValue(ctx, run->timers[best].fn);
        int argc = run->timers[best].argc;
        JSValue* args = NULL;
        if (argc > 0) {
            args = malloc((size_t)argc * sizeof(JSValue));
            if (!args) { JS_FreeValue(ctx, fn); JS_ThrowOutOfMemory(ctx); return -1; }
            for (int i = 0; i < argc; i++) args[i] = JS_DupValue(ctx, run->timers[best].args[i]);
        }
        if (!repeat) timer_free_entry(ctx, &run->timers[best]);
        JSValue res = JS_Call(ctx, fn, JS_UNDEFINED, argc, args);
        JS_FreeValue(ctx, fn);
        if (args) {
            for (int i = 0; i < argc; i++) JS_FreeValue(ctx, args[i]);
            free(args);
        }
        if (repeat) {
            for (int i = 0; i < run->timer_count; i++) {
                if (run->timers[i].active && !run->timers[i].cleared && run->timers[i].id == id) {
                    run->timers[i].due_ms = now_ms() + interval;
                    break;
                }
            }
        }
        if (JS_IsException(res)) return -1;
        JS_FreeValue(ctx, res);
        if (overdue(run)) return -1;
    }
    return run->why == WHY_NONE ? 0 : -1;
}

static int install_calls(JSContext* ctx, JSValue am, Run* run) {
    for (int i = 0; i < run->count; i++) {
        const char* name = run->names[i];
        const char* dot = strchr(name, '.');
        JSValue target = JS_DupValue(ctx, am);
        if (dot) {
            size_t max_len = run->flag_unlimited ? 4096 : MAX_NAME;
            size_t n = (size_t)(dot - name);
            if (n == 0 || n >= max_len) { JS_FreeValue(ctx, target); return -1; }
            char* space = malloc(n + 1);
            if (!space) { JS_FreeValue(ctx, target); return -1; }
            memcpy(space, name, n);
            space[n] = 0;
            JSValue inner = JS_GetPropertyStr(ctx, am, space);
            if (JS_IsUndefined(inner)) {
                inner = JS_NewObjectProto(ctx, JS_NULL);
                if (JS_SetPropertyStr(ctx, am, space, JS_DupValue(ctx, inner)) < 0) {
                    free(space);
                    JS_FreeValue(ctx, inner);
                    JS_FreeValue(ctx, target);
                    return -1;
                }
            }
            free(space);
            JS_FreeValue(ctx, target);
            target = inner;
            name = dot + 1;
        }
        JSValue fn = JS_NewCFunctionMagic(ctx, call_host, name, 2, JS_CFUNC_generic_magic, i);
        int ok = JS_SetPropertyStr(ctx, target, name, fn);
        JS_FreeValue(ctx, target);
        if (ok < 0) return -1;
    }
    JSValue wasm = JS_NewObjectProto(ctx, JS_NULL);
    if (JS_IsException(wasm)) return -1;
    if (JS_SetPropertyStr(ctx, wasm, "load", JS_NewCFunction(ctx, load_wasm, "load", 1)) < 0) {
        JS_FreeValue(ctx, wasm);
        return -1;
    }
    if (JS_SetPropertyStr(ctx, am, "wasm", wasm) < 0) return -1;
    return 0;
}

static int freeze_all(JSContext* ctx, JSValue am) {
    JSPropertyEnum* props = NULL;
    uint32_t n = 0;
    if (JS_GetOwnPropertyNames(ctx, &props, &n, am, JS_GPN_STRING_MASK) < 0) return -1;
    int failed = 0;
    for (uint32_t i = 0; i < n && !failed; i++) {
        JSValue v = JS_GetProperty(ctx, am, props[i].atom);
        if (JS_IsObject(v) && !JS_IsFunction(ctx, v) && JS_FreezeObject(ctx, v) < 0) failed = 1;
        JS_FreeValue(ctx, v);
    }
    JS_FreePropertyEnum(ctx, props, n);
    if (failed) return -1;
    return JS_FreezeObject(ctx, am);
}

static char* answer_of(char kind, const char* text, size_t length, int unlimited, size_t* out) {
    if (!unlimited && length > MAX_MESSAGE) length = MAX_MESSAGE;
    char* buffer = malloc(length + 2);
    if (!buffer) return NULL;
    buffer[0] = kind;
    if (length) memcpy(buffer + 1, text, length);
    buffer[length + 1] = 0;
    *out = length + 1;
    return buffer;
}

static char* failure(JSContext* ctx, Run* run, size_t* out) {
    static const char* const reasons[] = { "", "stopped", "the tool ran too long without doing anything", "the tool ran too long without doing anything", "the tool ran too long" };
    if (run->why == WHY_NONE && !run->unlimited_wasm_fuel && run->wasm_fuel <= 0) run->why = WHY_TOTAL;
    if (run->why == WHY_NONE && host_stopped(run)) run->why = WHY_STOPPED;
    if (run->why != WHY_NONE) {
        if (ctx) JS_FreeValue(ctx, JS_GetException(ctx));
        return answer_of(run->why == WHY_STOPPED ? 'S' : 'L', reasons[run->why], strlen(reasons[run->why]), run->flag_unlimited, out);
    }
    if (!ctx) return answer_of('E', "the tool could not start", 24, run->flag_unlimited, out);
    JSValue error = JS_GetException(ctx);
    JSValue stack = JS_IsError(error) ? JS_GetPropertyStr(ctx, error, "stack") : JS_UNDEFINED;
    size_t a = 0, b = 0;
    const char* message = JS_ToCStringLen(ctx, &a, error);
    const char* where = JS_IsString(stack) ? JS_ToCStringLen(ctx, &b, stack) : NULL;
    char* text = malloc(a + b + 32);
    char* result = NULL;
    if (text) {
        size_t n = 0;
        if (JS_IsNull(error) || JS_IsUndefined(error)) { memcpy(text, "out of memory", 13); n = 13; }
        else if (message) { memcpy(text, message, a); n = a; }
        if (where) { text[n++] = '\n'; memcpy(text + n, where, b); n += b; }
        result = answer_of('E', text, n, run->flag_unlimited, out);
        free(text);
    }
    if (message) JS_FreeCString(ctx, message);
    if (where) JS_FreeCString(ctx, where);
    JS_FreeValue(ctx, stack);
    JS_FreeValue(ctx, error);
    return result;
}

static JSContext* run_context(JSRuntime* rt, const Run* run) {
    JSContext* ctx = JS_NewContextRaw(rt);
    if (!ctx) return NULL;
    if (JS_AddIntrinsicBaseObjects(ctx) < 0 || JS_AddIntrinsicRegExp(ctx) < 0 || JS_AddIntrinsicJSON(ctx) < 0 || JS_AddIntrinsicMapSet(ctx) < 0) {
        JS_FreeContext(ctx);
        return NULL;
    }
    if (run->flag_intrinsics) {
        JS_AddIntrinsicRegExpCompiler(ctx);
        if (JS_AddIntrinsicDate(ctx) < 0
            || JS_AddIntrinsicEval(ctx) < 0
            || JS_AddIntrinsicProxy(ctx) < 0
            || JS_AddIntrinsicTypedArrays(ctx) < 0
            || JS_AddIntrinsicPromise(ctx) < 0
            || JS_AddIntrinsicBigInt(ctx) < 0
            || JS_AddIntrinsicWeakRef(ctx) < 0
            || JS_AddIntrinsicAToB(ctx) < 0
            || JS_AddIntrinsicDOMException(ctx) < 0) {
            JS_FreeContext(ctx);
            return NULL;
        }
    } else if (run->flag_async || run->flag_modules) {
        if (JS_AddIntrinsicPromise(ctx) < 0) {
            JS_FreeContext(ctx);
            return NULL;
        }
        if (run->flag_modules) {
            if (JS_AddIntrinsicEval(ctx) < 0) {
                JS_FreeContext(ctx);
                return NULL;
            }
            JS_AddIntrinsicRegExpCompiler(ctx);
        }
    }
    if (!run->flag_intrinsics) {
        JSValue global = JS_GetGlobalObject(ctx);
        static const char* const gone[] = { "eval", "queueMicrotask", "escape", "unescape", "SharedArrayBuffer", "Atomics", "WeakRef", "FinalizationRegistry" };
        for (size_t i = 0; i < sizeof gone / sizeof *gone; i++) {
            JSAtom atom = JS_NewAtom(ctx, gone[i]);
            JS_DeleteProperty(ctx, global, atom, 0);
            JS_FreeAtom(ctx, atom);
        }
        JS_FreeValue(ctx, global);
    }
    return ctx;
}

static uint8_t* compile(JSRuntime* rt, const char* source, size_t length, size_t* size, JSContext** error_ctx) {
    JSContext* ctx = JS_NewContextRaw(rt);
    if (!ctx) return NULL;
    if (JS_AddIntrinsicBaseObjects(ctx) < 0 || JS_AddIntrinsicEval(ctx) < 0) {
        JS_FreeContext(ctx);
        return NULL;
    }
    JS_AddIntrinsicRegExpCompiler(ctx);
    JSValue fn = JS_Eval(ctx, source, length, "main.js", JS_EVAL_TYPE_GLOBAL | JS_EVAL_FLAG_STRICT | JS_EVAL_FLAG_COMPILE_ONLY);
    if (JS_IsException(fn)) {
        *error_ctx = ctx;
        return NULL;
    }
    uint8_t* code = JS_WriteObject(ctx, size, fn, JS_WRITE_OBJ_BYTECODE);
    JS_FreeValue(ctx, fn);
    if (!code) {
        *error_ctx = ctx;
        return NULL;
    }
    uint8_t* copy = malloc(*size);
    if (copy) memcpy(copy, code, *size);
    js_free(ctx, code);
    JS_FreeContext(ctx);
    return copy;
}

static int word_boundary(char c) {
    return !((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '$');
}

static int looks_like_module(const char* src, size_t len) {
    size_t i = 0;
    while (i < len) {
        while (i < len && (src[i] == ' ' || src[i] == '\t' || src[i] == '\r' || src[i] == '\n')) i++;
        if (i >= len) break;
        if (i + 1 < len && src[i] == '/' && src[i + 1] == '/') {
            while (i < len && src[i] != '\n') i++;
            continue;
        }
        if (i + 1 < len && src[i] == '/' && src[i + 1] == '*') {
            i += 2;
            while (i + 1 < len && !(src[i] == '*' && src[i + 1] == '/')) i++;
            i += 2;
            continue;
        }
        if (len - i >= 7 && memcmp(src + i, "import", 6) == 0 && (src[i + 6] == ' ' || src[i + 6] == '\t' || src[i + 6] == '{' || src[i + 6] == '*' || src[i + 6] == '"' || src[i + 6] == '\'')) {
            return 1;
        }
        if (len - i >= 7 && memcmp(src + i, "export", 6) == 0 && word_boundary(src[i + 6]) && src[i + 6] != '(' && src[i + 6] != '.') {
            return 1;
        }
        while (i < len && src[i] != '\n' && src[i] != ';') i++;
        if (i < len) i++;
    }
    return 0;
}

static int function_name_ok(const char* name, int relaxed) {
    size_t n = name ? strlen(name) : 0;
    size_t max_len = relaxed ? 4096 : MAX_NAME;
    if (n == 0 || n >= max_len) return 0;
    for (size_t i = 0; i < n; i++) {
        char c = name[i];
        int ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (i > 0 && c >= '0' && c <= '9');
        if (relaxed) ok = ok || c == '_' || c == '$';
        if (!ok) return 0;
    }
    return 1;
}

char* tool_run(const ToolRequest* request, size_t* out) {
    *out = 0;
    if (!request || !request->host || !request->limits || request->call_count < 0)
        return answer_of('E', "bad request", 11, 0, out);
    const int64_t* limit = request->limits;
    uint64_t flags = (uint64_t)limit[TOOL_LIMIT_FLAGS];
    int flag_unlimited = (flags & TOOL_FLAG_UNLIMITED) != 0;
    if ((!flag_unlimited && request->call_count > MAX_CALLS) || !function_name_ok(request->function, flag_unlimited || (flags & TOOL_FLAG_JS_MODULES)))
        return answer_of('E', "bad request", 11, flag_unlimited, out);
    Run run;
    memset(&run, 0, sizeof run);
    run.host = request->host;
    run.names = request->calls;
    run.count = request->call_count;
    run.flags = flags;
    run.flag_intrinsics = (flags & TOOL_FLAG_JS_INTRINSICS) != 0;
    run.flag_modules = (flags & TOOL_FLAG_JS_MODULES) != 0;
    run.flag_async = (flags & TOOL_FLAG_JS_ASYNC) != 0;
    run.flag_no_freeze = (flags & TOOL_FLAG_NO_FREEZE) != 0;
    run.flag_unlimited = flag_unlimited;
    run.flag_wasm_relaxed = (flags & TOOL_FLAG_WASM_RELAXED) != 0;
    run.flag_wasi = (flags & TOOL_FLAG_WASI) != 0;

    if (flag_unlimited && limit[TOOL_LIMIT_TICKS_BETWEEN_CALLS] <= 0) {
        run.unlimited_ticks_between = 1;
    } else {
        run.ticks_between = limit[TOOL_LIMIT_TICKS_BETWEEN_CALLS] * 10;
    }
    if (flag_unlimited && limit[TOOL_LIMIT_TICKS_TOTAL] <= 0) {
        run.unlimited_ticks_total = 1;
    } else {
        run.ticks_total = limit[TOOL_LIMIT_TICKS_TOTAL] * 10;
    }
    if (flag_unlimited && limit[TOOL_LIMIT_MS_BETWEEN_CALLS] <= 0) {
        run.unlimited_ms = 1;
    } else {
        run.ms_between = limit[TOOL_LIMIT_MS_BETWEEN_CALLS];
    }
    if ((flag_unlimited || run.flag_wasm_relaxed) && limit[TOOL_LIMIT_WASM_FUEL] <= 0) {
        run.unlimited_wasm_fuel = 1;
        run.wasm.fuel = NULL;
    } else {
        run.wasm_fuel = limit[TOOL_LIMIT_WASM_FUEL];
        run.wasm.fuel = &run.wasm_fuel;
    }
    if ((flag_unlimited || run.flag_wasm_relaxed) && limit[TOOL_LIMIT_WASM_MODULES] <= 0) {
        run.wasm.instances_left = NULL;
    } else {
        run.wasm_modules = (int)limit[TOOL_LIMIT_WASM_MODULES];
        run.wasm.instances_left = &run.wasm_modules;
    }
    run.wasm.max_memory = limit[TOOL_LIMIT_WASM_MEMORY] > 0 ? (size_t)limit[TOOL_LIMIT_WASM_MEMORY] : 0;
    run.wasm.stopped = host_stopped;
    run.wasm.print = host_print;
    run.wasm.exchange = host_exchange;
    run.wasm.opaque = &run;
    if (run.flag_wasm_relaxed) run.wasm_opts.flags |= TOOL_WASM_FLAG_RELAXED;
    if (run.flag_wasi) run.wasm_opts.flags |= TOOL_WASM_FLAG_WASI;

    size_t max_name = flag_unlimited ? 4096 : MAX_NAME;
    for (int i = 0; i < run.count; i++) {
        const char* name = run.names[i];
        if (!name || strlen(name) >= max_name) return answer_of('E', "bad request", 11, flag_unlimited, out);
    }
    char* code = malloc(request->source_length + 1);
    char* data = malloc(request->args_length + 1);
    char* result = NULL;
    JSRuntime* rt = NULL;
    JSContext* ctx = NULL;
    JSValue mod_ns = JS_UNDEFINED;
    Heap heap;
    memset(&heap, 0, sizeof heap);
    heap.head.next = heap.head.prev = &heap.head;
    uint8_t* bytecode = NULL;
    if (!code || !data) { result = answer_of('E', "out of memory", 13, flag_unlimited, out); goto done; }
    memcpy(code, request->source, request->source_length);
    memcpy(data, request->args, request->args_length);
    code[request->source_length] = 0;
    data[request->args_length] = 0;
    if (flag_unlimited && limit[TOOL_LIMIT_MEMORY] <= 0) {
        heap.limit = SIZE_MAX;
    } else {
        heap.limit = (size_t)limit[TOOL_LIMIT_MEMORY] + (1 << 20);
    }
    rt = JS_NewRuntime2(&heap_functions, &heap);
    if (!rt) { result = answer_of('E', "out of memory", 13, flag_unlimited, out); goto done; }
    if (!(flag_unlimited && limit[TOOL_LIMIT_MEMORY] <= 0)) {
        JS_SetMemoryLimit(rt, (size_t)limit[TOOL_LIMIT_MEMORY]);
    }
    if (flag_unlimited && limit[TOOL_LIMIT_STACK] <= 0) {
        JS_SetMaxStackSize(rt, 0);
    } else {
        JS_SetMaxStackSize(rt, (size_t)limit[TOOL_LIMIT_STACK]);
    }
    JS_SetInterruptHandler(rt, interrupt, &run);
    if (run.flag_modules) {
        JS_SetModuleLoaderFunc2(rt, mod_normalize, mod_load, NULL, &run);
    }
    restart_clock(&run);
    heap.run = &run;

    int as_module = run.flag_modules && looks_like_module(code, request->source_length);
    if (!as_module) {
        size_t size = 0;
        JSContext* broken = NULL;
        bytecode = compile(rt, code, request->source_length, &size, &broken);
        if (!bytecode) {
            result = failure(broken, &run, out);
            if (broken) JS_FreeContext(broken);
            goto done;
        }
        ctx = run_context(rt, &run);
        if (!ctx) { result = answer_of('E', "out of memory", 13, flag_unlimited, out); goto done; }
        JS_SetContextOpaque(ctx, &run);
        if (run.flag_async && install_async_globals(ctx) < 0) { result = failure(ctx, &run, out); goto done; }
        if ((run.flag_intrinsics || run.flag_async) && install_console(ctx) < 0) { result = failure(ctx, &run, out); goto done; }
        JSValue fn = JS_ReadObject(ctx, bytecode, size, JS_READ_OBJ_BYTECODE);
        free(bytecode);
        bytecode = NULL;
        if (JS_IsException(fn)) { result = failure(ctx, &run, out); goto done; }
        JSValue top = JS_EvalFunction(ctx, fn);
        if (JS_IsException(top)) { result = failure(ctx, &run, out); goto done; }
        JS_FreeValue(ctx, top);
        if (run.flag_async && pump_async(ctx, &run, JS_UNDEFINED) < 0) { result = failure(ctx, &run, out); goto done; }
    } else {
        ctx = run_context(rt, &run);
        if (!ctx) { result = answer_of('E', "out of memory", 13, flag_unlimited, out); goto done; }
        JS_SetContextOpaque(ctx, &run);
        if (run.flag_async && install_async_globals(ctx) < 0) { result = failure(ctx, &run, out); goto done; }
        if ((run.flag_intrinsics || run.flag_async) && install_console(ctx) < 0) { result = failure(ctx, &run, out); goto done; }
        JSValue mod_val = JS_Eval(ctx, code, request->source_length, "main.js", JS_EVAL_TYPE_MODULE | JS_EVAL_FLAG_COMPILE_ONLY);
        if (JS_IsException(mod_val)) { result = failure(ctx, &run, out); goto done; }
        if (JS_ResolveModule(ctx, mod_val) < 0) {
            JS_FreeValue(ctx, mod_val);
            result = failure(ctx, &run, out);
            goto done;
        }
        JSModuleDef* m = JS_VALUE_GET_PTR(mod_val);
        JSValue meta = JS_GetImportMeta(ctx, m);
        if (!JS_IsException(meta)) {
            JS_DefinePropertyValueStr(ctx, meta, "url", JS_NewString(ctx, "main.js"), JS_PROP_C_W_E);
            JS_DefinePropertyValueStr(ctx, meta, "main", JS_NewBool(ctx, 1), JS_PROP_C_W_E);
            JS_FreeValue(ctx, meta);
        }
        JSValue keep_mod = JS_DupValue(ctx, mod_val);
        JSValue top = JS_EvalFunction(ctx, mod_val);
        if (JS_IsException(top)) {
            JS_FreeValue(ctx, keep_mod);
            result = failure(ctx, &run, out);
            goto done;
        }
        if (JS_IsPromise(top)) {
            if (run.flag_async && pump_async(ctx, &run, top) < 0) {
                JS_FreeValue(ctx, top);
                JS_FreeValue(ctx, keep_mod);
                result = failure(ctx, &run, out);
                goto done;
            }
            if (JS_PromiseState(ctx, top) == JS_PROMISE_REJECTED) {
                JSValue err = JS_PromiseResult(ctx, top);
                JS_FreeValue(ctx, top);
                JS_FreeValue(ctx, keep_mod);
                JS_Throw(ctx, err);
                result = failure(ctx, &run, out);
                goto done;
            }
        }
        JS_FreeValue(ctx, top);
        mod_ns = JS_GetModuleNamespace(ctx, m);
        JS_FreeValue(ctx, keep_mod);
    }

    JSValue main = JS_UNDEFINED;
    int has = 0;
    if (!JS_IsUndefined(mod_ns) && !JS_IsException(mod_ns)) {
        JSValue exp = JS_GetPropertyStr(ctx, mod_ns, request->function);
        if (JS_IsException(exp)) { result = failure(ctx, &run, out); goto done; }
        if (JS_IsFunction(ctx, exp)) {
            main = exp;
            has = 1;
        } else {
            JS_FreeValue(ctx, exp);
            JSValue def = JS_GetPropertyStr(ctx, mod_ns, "default");
            if (!JS_IsException(def) && JS_IsObject(def)) {
                JSValue sub = JS_GetPropertyStr(ctx, def, request->function);
                if (!JS_IsException(sub) && JS_IsFunction(ctx, sub)) {
                    main = sub;
                    has = 1;
                } else {
                    JS_FreeValue(ctx, sub);
                }
            }
            if (JS_IsException(def)) JS_FreeValue(ctx, JS_GetException(ctx));
            else JS_FreeValue(ctx, def);
        }
    }
    if (!has) {
        JSValue global = JS_GetGlobalObject(ctx);
        JSAtom name = JS_NewAtom(ctx, request->function);
        JSPropertyDescriptor own;
        has = name == JS_ATOM_NULL ? -1 : JS_GetOwnProperty(ctx, &own, global, name);
        if (has == 1) {
            main = JS_DupValue(ctx, own.value);
            JS_FreeValue(ctx, own.value);
            JS_FreeValue(ctx, own.getter);
            JS_FreeValue(ctx, own.setter);
        }
        if (name != JS_ATOM_NULL) JS_FreeAtom(ctx, name);
        JS_FreeValue(ctx, global);
        if (has < 0 && JS_HasException(ctx)) { JS_FreeValue(ctx, main); result = failure(ctx, &run, out); goto done; }
    }
    if (!JS_IsFunction(ctx, main)) {
        JS_FreeValue(ctx, main);
        char note[256];
        int n = snprintf(note, sizeof note, "main.js has no function %s", request->function);
        result = answer_of('E', note, n > 0 ? (size_t)n : 0, flag_unlimited, out);
        goto done;
    }
    JSValue am = JS_NewObjectProto(ctx, JS_NULL);
    JSValue list = JS_ParseJSON(ctx, data, request->args_length, "input");
    uint32_t argc = 0;
    int bad = JS_IsException(am) || JS_IsException(list) || !JS_IsArray(list) || install_calls(ctx, am, &run) < 0 || (!run.flag_no_freeze && freeze_all(ctx, am) < 0);
    if (!bad) {
        JSValue count = JS_GetPropertyStr(ctx, list, "length");
        bad = JS_ToUint32(ctx, &argc, count) < 0 || (!flag_unlimited && argc > 8);
        JS_FreeValue(ctx, count);
    }
    if (bad) {
        JS_FreeValue(ctx, list);
        JS_FreeValue(ctx, am);
        JS_FreeValue(ctx, main);
        if (JS_HasException(ctx)) result = failure(ctx, &run, out);
        else result = answer_of('E', "bad arguments", 13, flag_unlimited, out);
        goto done;
    }
    JSValue* args = malloc(((size_t)argc + 1) * sizeof(JSValue));
    if (!args) {
        JS_FreeValue(ctx, list);
        JS_FreeValue(ctx, am);
        JS_FreeValue(ctx, main);
        result = answer_of('E', "out of memory", 13, flag_unlimited, out);
        goto done;
    }
    int unread = 0;
    for (uint32_t i = 0; i < argc; i++) {
        args[i] = JS_GetPropertyUint32(ctx, list, i);
        if (JS_IsException(args[i])) unread = 1;
    }
    args[argc] = am;
    JS_FreeValue(ctx, list);
    if (unread) {
        for (uint32_t i = 0; i <= argc; i++) JS_FreeValue(ctx, args[i]);
        free(args);
        JS_FreeValue(ctx, main);
        result = failure(ctx, &run, out);
        goto done;
    }
    restart_clock(&run);
    JSValue value = JS_Call(ctx, main, JS_UNDEFINED, (int)argc + 1, args);
    for (uint32_t i = 0; i <= argc; i++) JS_FreeValue(ctx, args[i]);
    free(args);
    JS_FreeValue(ctx, main);
    if (JS_IsException(value) || run.why != WHY_NONE) {
        JS_FreeValue(ctx, value);
        result = failure(ctx, &run, out);
        goto done;
    }
    if (run.flag_async) {
        if (pump_async(ctx, &run, JS_IsPromise(value) ? value : JS_UNDEFINED) < 0) {
            JS_FreeValue(ctx, value);
            result = failure(ctx, &run, out);
            goto done;
        }
        if (JS_IsPromise(value)) {
            JSPromiseStateEnum st = JS_PromiseState(ctx, value);
            if (st == JS_PROMISE_FULFILLED) {
                JSValue unwrapped = JS_PromiseResult(ctx, value);
                JS_FreeValue(ctx, value);
                value = unwrapped;
            } else if (st == JS_PROMISE_REJECTED) {
                JSValue err = JS_PromiseResult(ctx, value);
                JS_FreeValue(ctx, value);
                JS_Throw(ctx, err);
                result = failure(ctx, &run, out);
                goto done;
            }
        }
    }
    JSValue json = JS_JSONStringify(ctx, value, JS_UNDEFINED, JS_UNDEFINED);
    JS_FreeValue(ctx, value);
    if (JS_IsException(json)) { result = failure(ctx, &run, out); goto done; }
    size_t length = 0;
    const char* text = JS_IsUndefined(json) ? NULL : JS_ToCStringLen(ctx, &length, json);
    if (!flag_unlimited && text && length > MAX_MESSAGE) result = answer_of('E', "the result is too large", 23, flag_unlimited, out);
    else result = text ? answer_of('R', text, length, flag_unlimited, out) : answer_of('R', "null", 4, flag_unlimited, out);
    if (text) JS_FreeCString(ctx, text);
    JS_FreeValue(ctx, json);
done:
    if (ctx) {
        timers_free_all(ctx, &run);
        if (!JS_IsUndefined(mod_ns)) JS_FreeValue(ctx, mod_ns);
        JS_FreeContext(ctx);
    }
    if (rt) JS_FreeRuntime(rt);
#ifdef AM_TOOL_LEAKS
    if (heap.head.next != &heap.head) {
        char note[64];
        int n = snprintf(note, sizeof note, "leaked %zu bytes", heap.used);
        free(result);
        result = answer_of('E', note, n > 0 ? (size_t)n : 0, flag_unlimited, out);
    }
#endif
    heap_release(&heap);
    free(bytecode);
    free(code);
    free(data);
    return result;
}
