package com.example.sshdsftpclientdemo.util;

import lombok.Data;

import javax.validation.constraints.NotBlank;

/**
 * @author cuijie
 * @date 2023/8/10 16:07
 */
@Data
public class FileArgsReq {
    @NotBlank(message = "文件下载类型不能为空")
    private String fileType;
    @NotBlank(message = "源文件路径不能为空")
    private String sourceFilePath;
    @NotBlank(message = "源文件名称不能为空")
    private String sourceFileName;
    @NotBlank(message = "存放文件路径不能为空")
    private String targetFilePath;
    private String targetFileName;
    @NotBlank(message = "文件服务器ip不能为空")
    private String fileHost;
    @NotBlank(message = "文件服务器端口不能为空")
    private String filePort;
    @NotBlank(message = "文件服务器用户名不能为空")
    private String username;
    @NotBlank(message = "文件服务器密码不能为空")
    private String password;
    private String privateKeyPath;
    private String timeout;
    private Boolean deccryflag;
}
