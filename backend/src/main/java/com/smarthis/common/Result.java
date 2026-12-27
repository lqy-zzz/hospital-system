package com.smarthis.common;

public record Result<T>(int code, String message, T data, long timestamp) {
    public static <T> Result<T> ok(T data) {
        return new Result<>(200, "ok", data, System.currentTimeMillis());
    }

    public static Result<Object> error(int code, String message, Object data) {
        return new Result<>(code, message, data, System.currentTimeMillis());
    }
}
