package com.example.sshdsftpclientdemo.util;

import cn.hutool.crypto.SmUtil;
import cn.hutool.crypto.symmetric.SymmetricCrypto;
import cn.hutool.extra.ftp.Ftp;
import cn.hutool.extra.ftp.FtpMode;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.net.ftp.FTPClient;
import org.springframework.util.StringUtils;

import javax.validation.ValidationException;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * @author cuijie
 * @date 2025/5/13 14:31
 */
@Slf4j
public class FileUtil {
    private static final String MESSAGE = "message";

    public static FileArgsResult downloadFile(FileArgsReq fileArgsReq) {
        FileArgsResult downloadResult = new FileArgsResult();
        try {
            ValidationUtil.valid(fileArgsReq);
            if (!StringUtils.hasText(fileArgsReq.getTargetFileName())) {
                fileArgsReq.setTargetFileName(fileArgsReq.getSourceFileName());
            }
            Path targetFile = Paths.get(fileArgsReq.getTargetFilePath(), fileArgsReq.getTargetFileName());
            Files.createDirectories(targetFile.getParent());
            if (FtpTypeEnum.FTP.getName().equals(fileArgsReq.getFileType())) {
                try (Ftp ftp = new Ftp(fileArgsReq.getFileHost(), Integer.parseInt(fileArgsReq.getFilePort()), fileArgsReq.getUsername(), getPassword(fileArgsReq.getPassword(), fileArgsReq.getDeccryflag()))) {
                    //Passive 服务端开放端口，供客户端连接传文件
                    ftp.setMode(FtpMode.Passive);
                    String remoteFile;
                    if (fileArgsReq.getSourceFilePath().endsWith("/")) {
                        remoteFile = fileArgsReq.getSourceFilePath() + fileArgsReq.getSourceFileName();
                    } else {
                        remoteFile = fileArgsReq.getSourceFilePath() + "/" + fileArgsReq.getSourceFileName();
                    }
                    if (!ftp.existFile(remoteFile)) {
                        log.info("待下载文件{}不存在", remoteFile);
                        throw new BizException("F101", "待下载文件不存在");
                    }
                    File localFile = targetFile.toFile();
                    //下载文件
                    ftp.download(remoteFile, localFile);
                }
            } else if (FtpTypeEnum.SFTP.getName().equals(fileArgsReq.getFileType()) ||
                    FtpTypeEnum.SCP.getName().equals(fileArgsReq.getFileType()) ||
                    FtpTypeEnum.RCP.getName().equals(fileArgsReq.getFileType())) {
                SshdSftpTemplate.upload(fileArgsReq);
                /*SSHExecutor ssh = new SSHExecutor();
                JSONObject sessionJsons = ssh.getSSHSession(fileArgsReq.getUsername(), getPassword(fileArgsReq.getPassword(), fileArgsReq.getDeccryflag()), fileArgsReq.getFileHost(), Integer.valueOf(fileArgsReq.getFilePort()));
                if (StringUtils.hasText(fileArgsReq.getTimeout())) {
                    ssh.closeSession(Integer.parseInt(fileArgsReq.getTimeout()) * 1000, sessionJsons);
                }
                JSONObject json = SftpUtils.sftp(sessionJsons, fileArgsReq.getTargetFilePath(), fileArgsReq.getSourceFilePath(), fileArgsReq.getTargetFileName(), fileArgsReq.getSourceFileName(), false,
                        SftpUtils.SFTP_TYPE_DOWNLOAD);
                ssh.close(sessionJsons);
                if (!json.getBoolean("code")) {
                    throw new Exception(json.getString(MESSAGE));
                }*/
            } else {
                throw new RuntimeException("不支持的文件下载类型");
            }
            log.info("下载文件完成：{}", targetFile);
            if (!Files.exists(targetFile)) {
                log.info("本地文件不存在，下载失败");
                throw new BizException("F101", "下载文件失败");
            }
            downloadResult.setResult(true);
            downloadResult.setMsg("文件下载完成");
        } catch (Exception e) {
            log.error("下载文件异常：", e);
            downloadResult.setResult(false);
            if (e instanceof ValidationException) {
                ValidationException exception = (ValidationException) e;
                downloadResult.setMsg(exception.getMessage());
            } else if (e instanceof BizException) {
                BizException exception = (BizException) e;
                downloadResult.setMsg(exception.getMessage());
            } else {
                downloadResult.setMsg("下载文件失败");
            }
        }
        return downloadResult;
    }

    public static FileArgsResult uploadFile(FileArgsReq fileArgsReq) {
        FileArgsResult downloadResult = new FileArgsResult();
        try {
            ValidationUtil.valid(fileArgsReq);
            if (!StringUtils.hasText(fileArgsReq.getTargetFileName())) {
                fileArgsReq.setTargetFileName(fileArgsReq.getSourceFileName());
            }
            Path sourcePath = Paths.get(fileArgsReq.getSourceFilePath(), fileArgsReq.getSourceFileName());
            if (Files.notExists(sourcePath)) {
                throw new BizException("F100", "源文件不存在");
            }
            Path targetPath = Paths.get(fileArgsReq.getTargetFilePath(), fileArgsReq.getTargetFileName());
            if (FtpTypeEnum.FTP.getName().equals(fileArgsReq.getFileType())) {
                try (Ftp ftp = new Ftp(fileArgsReq.getFileHost(), Integer.parseInt(fileArgsReq.getFilePort()), fileArgsReq.getUsername(), getPassword(fileArgsReq.getPassword(), fileArgsReq.getDeccryflag()));
                     InputStream inputStream = Files.newInputStream(sourcePath);
                ) {
                    ftp.setMode(FtpMode.Passive);
                    ftp.mkDirs(fileArgsReq.getTargetFilePath());
//                    ftp.upload(targetPath.toString(), sourcePath.toFile());
                    FTPClient client = ftp.getClient();
                    boolean success = client.storeFile(targetPath.toString(), inputStream);
                    if (success) {
                        log.debug("上传文件:{} 到FTP服务器远端目录:{} 成功", sourcePath, targetPath);
                    } else {
                        downloadResult.setResult(false);
                        downloadResult.setMsg("文件上传失败");
                        return downloadResult;
                    }
                }
            } else if (FtpTypeEnum.SFTP.getName().equals(fileArgsReq.getFileType()) ||
                    FtpTypeEnum.SCP.getName().equals(fileArgsReq.getFileType()) ||
                    FtpTypeEnum.RCP.getName().equals(fileArgsReq.getFileType())) {
                /*SSHExecutor ssh = new SSHExecutor();
                JSONObject sessionJsons = ssh.getSSHSession(fileArgsReq.getUsername(), getPassword(fileArgsReq.getPassword(), fileArgsReq.getDeccryflag()), fileArgsReq.getFileHost(), Integer.valueOf(fileArgsReq.getFilePort()));
                if (StringUtils.hasText(fileArgsReq.getTimeout())) {
                    ssh.closeSession(Integer.parseInt(fileArgsReq.getTimeout()) * 1000, sessionJsons);
                }
                JSONObject json = SftpUtils.sftp(sessionJsons, fileArgsReq.getSourceFilePath(), fileArgsReq.getTargetFilePath(), fileArgsReq.getSourceFileName(), fileArgsReq.getTargetFileName(), false,
                        SftpUtils.SFTP_TYPE_UPLOAD);
                ssh.close(sessionJsons);
                if (!json.getBoolean("code")) {
                    throw new Exception(json.getString(MESSAGE));
                }*/
                SshdSftpTemplate.upload(fileArgsReq);
                if (log.isDebugEnabled()) {
                    log.debug("上传文件:{} 到SFTP服务器远端目录:{} 成功", sourcePath, targetPath);
                }
            } else {
                throw new BizException("不支持的文件上传类型");
            }
            downloadResult.setResult(true);
            downloadResult.setMsg("文件上传完成");
        } catch (Exception e) {
            log.error("上传文件异常：", e);
            downloadResult.setResult(false);
            if (e instanceof ValidationException) {
                ValidationException exception = (ValidationException) e;
                downloadResult.setMsg(exception.getMessage());
            } else if (e instanceof BizException) {
                BizException exception = (BizException) e;
                downloadResult.setMsg(exception.getMessage());
            } else {
                downloadResult.setMsg("上传文件失败");
            }
        }
        return downloadResult;
    }

    private static String getPassword(String password, Boolean deccryflag) {
        if (!deccryflag) {
            return password;
        }
        log.debug("解密文件配置密码");
        try {
            String sm4Key = "1111111111111111";
            SymmetricCrypto sm4 = SmUtil.sm4(sm4Key.getBytes(StandardCharsets.UTF_8));
            return sm4.decryptStr(password);
        } catch (Exception e) {
            log.error("密码解密失败：", e);
            throw new BizException("T304", "文件配置密码解密失败");
        }
    }
}
