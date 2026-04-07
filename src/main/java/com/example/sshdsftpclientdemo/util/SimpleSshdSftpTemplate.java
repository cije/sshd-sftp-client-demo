package com.example.sshdsftpclientdemo.util;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.FilePasswordProvider;
import org.apache.sshd.common.config.keys.loader.openssh.OpenSSHKeyPairResourceParser;
import org.apache.sshd.common.util.io.resource.PathResource;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.apache.sshd.sftp.common.SftpConstants;
import org.apache.sshd.sftp.common.SftpException;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.KeyPair;
import java.util.Collection;
import java.util.concurrent.TimeUnit;

/**
 * 简化版 SFTP 工具类（无连接池）
 * 适用于低频调用场景，每次创建新连接，用完即关
 */
@Slf4j
public class SimpleSshdSftpTemplate {

    private static final int BUFFER_SIZE = 8192;
    private static final int CONNECT_TIMEOUT = 30;
    private static final int AUTH_TIMEOUT = 30;

    // ==================== 上传 ====================
    public static void upload(FileArgsReq req) throws Exception {
        log.debug("开始上传文件: {} -> {}", req.getSourceFilePath(), req.getTargetFilePath());

        SshClient client = null;
        ClientSession session = null;

        try {
            // 创建客户端和会话
            client = createClient();
            session = createSession(client, req);

            // 创建目录
            mkdirsSafe(session, req.getTargetFilePath());

            // 上传文件
            Path local = buildLocalPath(req.getSourceFilePath(), req.getSourceFileName());
            String remote = buildRemotePath(req.getTargetFilePath(), req.getTargetFileName());

            try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
                try (OutputStream os = sftp.write(remote)) {
                    Files.copy(local, os);
                }
            }

            log.debug("文件上传成功: {}", remote);
        } catch (Exception e) {
            log.error("文件上传失败: {}", e.getMessage(), e);
            throw e;
        } finally {
            // 确保资源释放
            safeClose(session);
            safeStopClient(client);
        }
    }

    // ==================== 下载 ====================
    public static void download(FileArgsReq req) throws Exception {
        log.debug("开始下载文件: {} -> {}", req.getSourceFilePath(), req.getTargetFilePath());

        Path localDir = Paths.get(req.getTargetFilePath());
        if (!Files.exists(localDir)) {
            Files.createDirectories(localDir);
        }

        SshClient client = null;
        ClientSession session = null;

        try {
            // 创建客户端和会话
            client = createClient();
            session = createSession(client, req);

            // 下载文件
            String remote = buildRemotePath(req.getSourceFilePath(), req.getSourceFileName());
            String localFileName = StringUtils.hasText(req.getTargetFileName())
                    ? req.getTargetFileName()
                    : req.getSourceFileName();
            Path local = localDir.resolve(localFileName);

            try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
                 InputStream is = sftp.read(remote);
                 OutputStream os = Files.newOutputStream(local, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {

                byte[] buffer = new byte[BUFFER_SIZE];
                int bytesRead;
                long totalBytes = 0;

                while ((bytesRead = is.read(buffer)) != -1) {
                    os.write(buffer, 0, bytesRead);
                    totalBytes += bytesRead;
                }
                os.flush();

                log.debug("文件下载成功: {}, 大小: {} bytes", remote, totalBytes);
            }
        } catch (Exception e) {
            log.error("文件下载失败: {}", e.getMessage(), e);
            throw e;
        } finally {
            // 确保资源释放
            safeClose(session);
            safeStopClient(client);
        }
    }

    // ==================== 创建 SshClient ====================
    private static SshClient createClient() {
        SshClient client = SshClient.setUpDefaultClient();
        client.start();
        log.debug("SshClient 启动成功");
        return client;
    }

    // ==================== 创建 Session ====================
    private static ClientSession createSession(SshClient client, FileArgsReq req) throws Exception {
        log.debug("创建新 Session: {}:{}", req.getFileHost(), req.getFilePort());

        ClientSession session = client.connect(
                req.getUsername(),
                req.getFileHost(),
                Integer.parseInt(req.getFilePort())
        ).verify(CONNECT_TIMEOUT, TimeUnit.SECONDS).getSession();

        // 认证
        if (StringUtils.hasText(req.getPassword())) {
            session.addPasswordIdentity(req.getPassword());
        } else if (StringUtils.hasText(req.getPrivateKeyPath())) {
            Path privateKeyPath = Paths.get(req.getPrivateKeyPath());
            Collection<KeyPair> keys = OpenSSHKeyPairResourceParser.INSTANCE.loadKeyPairs(
                    session, new PathResource(privateKeyPath), FilePasswordProvider.EMPTY);
            session.addPublicKeyIdentity(keys.iterator().next());
        }

        session.auth().verify(AUTH_TIMEOUT, TimeUnit.SECONDS);
        log.debug("Session 认证成功");

        return session;
    }

    // ==================== 安全创建目录 ====================
    private static void mkdirsSafe(ClientSession session, String path) throws Exception {
        if (!StringUtils.hasText(path)) {
            return;
        }

        try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            boolean isAbsolute = path.startsWith("/");
            StringBuilder current = new StringBuilder();
            if (isAbsolute) {
                current.append("/");
            }

            String[] parts = path.split("/");
            for (String part : parts) {
                if (!StringUtils.hasText(part)) {
                    continue;
                }

                if (current.length() > 0 && !current.toString().endsWith("/")) {
                    current.append("/");
                }
                current.append(part);
                String dir = current.toString();

                try {
                    sftp.stat(dir);
                } catch (SftpException e) {
                    if (e.getStatus() == SftpConstants.SSH_FX_NO_SUCH_FILE) {
                        try {
                            sftp.mkdir(dir);
                        } catch (SftpException ex) {
                            if (ex.getStatus() != SftpConstants.SSH_FX_FAILURE) {
                                throw ex;
                            }
                            try {
                                sftp.stat(dir);
                            } catch (SftpException statEx) {
                                throw ex;
                            }
                        }
                    } else {
                        throw e;
                    }
                }
            }
        }
    }

    // ==================== 工具方法 ====================
    private static Path buildLocalPath(String filePath, String fileName) {
        if (StringUtils.hasText(fileName)) {
            return Paths.get(filePath, fileName);
        }
        return Paths.get(filePath);
    }

    private static String buildRemotePath(String dirPath, String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return dirPath;
        }
        return dirPath.endsWith("/") ? dirPath + fileName : dirPath + "/" + fileName;
    }

    private static void safeClose(ClientSession session) {
        if (session != null && session.isOpen()) {
            try {
                session.close(true);
                log.debug("Session 已关闭");
            } catch (Exception e) {
                log.warn("关闭 Session 异常", e);
            }
        }
    }

    private static void safeStopClient(SshClient client) {
        if (client != null && client.isStarted()) {
            try {
                client.stop();
                log.debug("SshClient 已停止");
            } catch (Exception e) {
                log.warn("停止 SshClient 异常", e);
            }
        }
    }
}
