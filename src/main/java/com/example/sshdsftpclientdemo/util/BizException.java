package com.example.sshdsftpclientdemo.util;

import lombok.Setter;

@Setter
public class BizException extends RuntimeException {
    private String code = "500";
    private String message;
    private String errorLocation;
    private String msg;

    public BizException(String message) {
        super(message);
        this.message = message;
        this.msg = message;
    }

    public BizException(String code, String message) {
        super(message);
        this.code = code;
        this.message = message;
        this.msg = message;
    }

    public BizException(Exception e) {
        super(e);
        this.message = e.getMessage();
        this.msg = e.getMessage();
    }

    public String getCode() {
        return this.code;
    }

    public String getMsg() {
        return this.msg;
    }

    @Override
    public String getMessage() {
        return "code='" + this.code + '\'' + ", message='" + this.message + '\'' + ", errorLocation='" + this.errorLocation + "';";
    }

    public String getErrorLocation() {
        return this.errorLocation;
    }

}
