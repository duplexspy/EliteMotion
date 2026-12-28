#ifndef AM_TOOL_CORE_H
#define AM_TOOL_CORE_H

#include <stddef.h>
#include <stdint.h>

enum {
    TOOL_LIMIT_MEMORY,
    TOOL_LIMIT_STACK,
    TOOL_LIMIT_TICKS_BETWEEN_CALLS,
    TOOL_LIMIT_TICKS_TOTAL,
    TOOL_LIMIT_MS_BETWEEN_CALLS,
    TOOL_LIMIT_WASM_FUEL,
    TOOL_LIMIT_WASM_MEMORY,
    TOOL_LIMIT_WASM_MODULES,
    TOOL_LIMIT_FLAGS,
    TOOL_LIMIT_COUNT
};

#define TOOL_FLAG_JS_INTRINSICS (1 << 0)
#define TOOL_FLAG_JS_MODULES    (1 << 1)
#define TOOL_FLAG_JS_ASYNC      (1 << 2)
#define TOOL_FLAG_NO_FREEZE     (1 << 3)
#define TOOL_FLAG_UNLIMITED     (1 << 4)
#define TOOL_FLAG_WASM_RELAXED  (1 << 5)
#define TOOL_FLAG_WASI          (1 << 6)
#define TOOL_FLAG_ALL           0x7F

typedef struct {
    void* opaque;
    char* (*call)(void* opaque, int index, const char* json, size_t length, size_t* answer_length);
    int (*stopped)(void* opaque);
    int (*file)(void* opaque, const char* name, const uint8_t** data, size_t* length);
    void (*print)(void* opaque, const char* text, size_t length);
} ToolHost;

typedef struct {
    const char* source;
    size_t source_length;
    const char* function;
    const char* args;
    size_t args_length;
    const char* const* calls;
    int call_count;
    const int64_t* limits;
    const ToolHost* host;
} ToolRequest;

char* tool_run(const ToolRequest* request, size_t* length);

#endif
