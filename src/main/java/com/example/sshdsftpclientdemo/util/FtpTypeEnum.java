package com.example.sshdsftpclientdemo.util;


/**
 * ftp枚举类型
 */
public enum FtpTypeEnum {
    FTP("01"),
    SFTP("02"),
    RCP("03"),
    SCP("04"),
    HTTP("05"),
    NAS("06"),
    SDK("07"),
    SHELL("08");

    private final String name;

    FtpTypeEnum(String name) {
        this.name = name;
    }

    public String getName() {
        return this.name;
    }
}
