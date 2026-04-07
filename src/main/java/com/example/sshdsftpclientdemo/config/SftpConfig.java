package com.example.sshdsftpclientdemo.config;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;

/**
 *
 * @author cuijie
 * @date 2026/4/7 17:22
 */
@Slf4j
@Data
public class SftpConfig {
    // 连接池配置
    // 每个主机最大会话数
    private int maxSessionPerHost = 10;
    // Session 空闲超时 5 分钟
    private long sessionIdleTimeOut = 300000;
    // 获取连接超时 5 秒
    private long borrowTimeOut = 5000;
    // 连接超时 30 秒
    private int connectTimeOut = 30;
    // 认证超时 20 秒
    private int authTimeOut = 20;
    // 是否启用健康检查
    private boolean enableHealthCheck = true;


    private static SftpConfig INSTANCE = new SftpConfig();

    public static SftpConfig getInstance() {
        return INSTANCE;
    }
}
