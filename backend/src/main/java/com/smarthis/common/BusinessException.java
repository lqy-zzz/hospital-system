package com.smarthis.common;

public class BusinessException extends RuntimeException {
    private final int code;
    private final Object data;

    public BusinessException(int code, String message) {
        this(code, message, null);
    }

    public BusinessException(int code, String message, Object data) {
        super(message);
        this.code = code;
        this.data = data;
    }

    public int code() {
        return code;
    }

    public Object data() {
        return data;
    }

    public static void require(boolean valid, int code, String message) {
        if (!valid) throw new BusinessException(code, message);
    }

    public static <T> T found(T value) {
        require(value != null, 404, "记录不存在");
        return value;
    }

    public static void changed(int rows) {
        require(rows == 1, 409, "资源不足或状态已变化，请刷新后重试");
    }
}
