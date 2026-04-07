package com.example.sshdsftpclientdemo.util;

import com.example.sshdsftpclientdemo.config.SftpConfig;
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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;

@Slf4j
public class SshdSftpTemplate {


    // SshClient 缓存：key = host:port:username
    private static final Map<String, SshClient> CLIENT_CACHE = new ConcurrentHashMap<>();

    // Session 连接池：key = host:port:username, value = Session 队列
    private static final Map<String, LinkedBlockingDeque<ClientSession>> SESSION_POOL = new ConcurrentHashMap<>();

    // 传输缓冲区大小 8KB
    private static final int BUFFER_SIZE = 8192;

    // ==================== 上传 ====================
    public static void upload(FileArgsReq req) throws Exception {
        log.debug("开始上传文件: {} -> {}", req.getSourceFilePath(), req.getTargetFilePath());

        ClientSession session = borrowSession(req);
        boolean success = false;
        try {
            mkdirsSafe(session, req.getTargetFilePath());

            Path local = buildLocalPath(req.getSourceFilePath(), req.getSourceFileName());
            String remote = buildRemotePath(req.getTargetFilePath(), req.getTargetFileName());

            try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
                try (OutputStream os = sftp.write(remote)) {
                    Files.copy(local, os);
                }
            }
            success = true;
            log.debug("文件上传成功: {}", remote);
        } catch (Exception e) {
            log.error("文件上传失败: {}", e.getMessage(), e);
            throw e;
        } finally {
            returnSession(req, session, success);
        }
    }

    // ==================== 下载 ====================
    public static void download(FileArgsReq req) throws Exception {
        log.debug("开始下载文件: {} -> {}", req.getSourceFilePath(), req.getTargetFilePath());

        Path localDir = Paths.get(req.getTargetFilePath());
        if (!Files.exists(localDir)) {
            Files.createDirectories(localDir);
        }

        ClientSession session = borrowSession(req);
        boolean success = false;
        try {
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
            success = true;
        } catch (Exception e) {
            log.error("文件下载失败: {}", e.getMessage(), e);
            throw e;
        } finally {
            returnSession(req, session, success);
        }
    }

    // ==================== 从连接池获取 Session ====================
    private static ClientSession borrowSession(FileArgsReq req) throws Exception {
        String key = buildSessionKey(req);

        // 获取或创建 Session 队列
        LinkedBlockingDeque<ClientSession> pool = SESSION_POOL.computeIfAbsent(key, k ->
                new LinkedBlockingDeque<>(SftpConfig.getInstance().getMaxSessionPerHost())
        );

        // 先尝试非阻塞获取
        ClientSession session = pool.poll();

        // 如果池中有空闲 Session，检查有效性
        if (session != null) {
            if (!session.isOpen()) {
                log.warn("Session 已关闭，创建新连接: {}", key);
                safeClose(session);
                return createNewSession(req);
            }

            // 检查 Session 是否超时
            long lastUsedTime = (long) session.getProperties().getOrDefault("lastUsedTime", 0L);
            if (System.currentTimeMillis() - lastUsedTime > SftpConfig.getInstance().getSessionIdleTimeOut()) {
                log.debug("Session 空闲超时，创建新连接: {}", key);
                safeClose(session);
                return createNewSession(req);
            }

            // 健康检查：检测连接是否被防火墙关闭
            if (SftpConfig.getInstance().isEnableHealthCheck() && !isSessionHealthy(session)) {
                log.warn("Session 健康检查失败，创建新连接: {}", key);
                safeClose(session);
                return createNewSession(req);
            }

            // Session 有效，直接复用
            log.debug("复用 Session: {}, 池大小: {}", key, pool.size());
            return session;
        }

        // 池中没有空闲 Session，尝试带超时等待（最多等待 BORROW_TIMEOUT）
        // 这样可以等待其他线程归还 Session，避免频繁创建新连接
        try {
            session = pool.poll(SftpConfig.getInstance().getBorrowTimeOut(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("获取 SFTP 连接被中断", e);
        }

        // 等待后获取到 Session，同样需要检查有效性
        if (session != null) {
            if (!session.isOpen()) {
                log.warn("等待后获取的 Session 已关闭，创建新连接: {}", key);
                safeClose(session);
                return createNewSession(req);
            }

            long lastUsedTime = (long) session.getProperties().getOrDefault("lastUsedTime", 0L);
            if (System.currentTimeMillis() - lastUsedTime > SftpConfig.getInstance().getSessionIdleTimeOut()) {
                log.debug("等待后获取的 Session 已超时，创建新连接: {}", key);
                safeClose(session);
                return createNewSession(req);
            }

            // 健康检查
            if (SftpConfig.getInstance().isEnableHealthCheck() && !isSessionHealthy(session)) {
                log.warn("等待后获取的 Session 健康检查失败，创建新连接: {}", key);
                safeClose(session);
                return createNewSession(req);
            }

            log.debug("等待后复用 Session: {}, 池大小: {}", key, pool.size());
            return session;
        }

        // 超时仍未获取到 Session，创建新的（突破池限制）
        log.warn("获取 Session 超时({}ms)，创建临时连接: {}", SftpConfig.getInstance().getBorrowTimeOut(), key);
        return createNewSession(req);
    }

    // ==================== 归还 Session 到连接池 ====================
    private static void returnSession(FileArgsReq req, ClientSession session, boolean success) {
        String key = buildSessionKey(req);

        if (session == null) {
            return;
        }

        // 如果操作失败或 Session 已关闭，直接关闭不归还
        if (!success || !session.isOpen()) {
            log.debug("关闭 Session: {}, 原因: {}", key, success ? "已关闭" : "操作失败");
            safeClose(session);
            return;
        }

        LinkedBlockingDeque<ClientSession> pool = SESSION_POOL.get(key);
        if (pool != null && pool.offer(session)) {
            // 更新最后使用时间
            session.getProperties().put("lastUsedTime", System.currentTimeMillis());
            log.debug("Session 归还成功: {}, 池大小: {}", key, pool.size());
        } else {
            // 连接池已满或不存在，关闭该 Session
            log.debug("连接池已满，关闭 Session: {}", key);
            safeClose(session);
        }
    }

    // ==================== 创建新的 Session ====================
    private static ClientSession createNewSession(FileArgsReq req) throws Exception {
        String clientKey = buildClientKey(req);
        log.debug("创建新 Session: {}", clientKey);

        // 获取或创建 SshClient
        SshClient client = CLIENT_CACHE.computeIfAbsent(clientKey, k -> {
            SshClient sshClient = SshClient.setUpDefaultClient();
            sshClient.start();
            log.info("SshClient 启动成功: {}", k);
            return sshClient;
        });

        ClientSession session = null;
        try {
            // 创建并认证 Session
            session = client.connect(req.getUsername(), req.getFileHost(), Integer.parseInt(req.getFilePort()))
                    .verify(SftpConfig.getInstance().getConnectTimeOut(), TimeUnit.SECONDS)
                    .getSession();

            if (StringUtils.hasText(req.getPassword())) {
                session.addPasswordIdentity(req.getPassword());
            } else if (StringUtils.hasText(req.getPrivateKeyPath())) {
                Path privateKeyPath = Paths.get(req.getPrivateKeyPath());
                Collection<KeyPair> keys = OpenSSHKeyPairResourceParser.INSTANCE.loadKeyPairs(
                        session, new PathResource(privateKeyPath), FilePasswordProvider.EMPTY);
                session.addPublicKeyIdentity(keys.iterator().next());
            }

            session.auth().verify(SftpConfig.getInstance().getAuthTimeOut(), TimeUnit.SECONDS);
            session.getProperties().put("lastUsedTime", System.currentTimeMillis());
            log.debug("Session 认证成功: {}", clientKey);

            return session;
        } catch (Exception e) {
            // 认证失败，关闭 Session 避免泄漏
            if (session != null) {
                safeClose(session);
            }
            log.error("Session 创建或认证失败: {}", clientKey, e);
            throw e;
        }
    }

    // ==================== 安全关闭 Session ====================
    private static void safeClose(ClientSession session) {
        if (session != null && session.isOpen()) {
            try {
                session.close(true);
            } catch (Exception ignored) {
            }
        }
    }

    // ==================== 健康检查：检测连接是否有效 ====================
    private static boolean isSessionHealthy(ClientSession session) {
        try {
            // 方法 1：检查 Session 状态
            if (!session.isOpen()) {
                return false;
            }

            // 方法 2：尝试创建一个临时的 SftpClient 并执行 stat(".")
            // 这是一个轻量级操作，可以检测底层 TCP 连接是否正常
            try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
                sftp.stat(".");  // 查询当前目录，非常轻量的操作
            }

            return true;
        } catch (Exception e) {
            log.debug("Session 健康检查失败: {}", e.getMessage());
            return false;
        }
    }

    // ==================== 构建本地文件路径 ====================
    private static Path buildLocalPath(String filePath, String fileName) {
        if (StringUtils.hasText(fileName)) {
            return Paths.get(filePath, fileName);
        }
        return Paths.get(filePath);
    }

    // ==================== 构建远程文件路径 ====================
    private static String buildRemotePath(String dirPath, String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return dirPath;
        }
        return dirPath.endsWith("/") ? dirPath + fileName : dirPath + "/" + fileName;
    }

    // ==================== 构建 Session Key ====================
    private static String buildSessionKey(FileArgsReq req) {
        return req.getFileHost() + ":" + req.getFilePort() + ":" + req.getUsername();
    }

    // ==================== 构建 Client Key ====================
    private static String buildClientKey(FileArgsReq req) {
        return req.getFileHost() + ":" + req.getFilePort() + ":" + req.getUsername();
    }


    // ==================== 安全创建目录（并发安全） ====================
    private static void mkdirsSafe(ClientSession session, String path) throws Exception {
        if (!StringUtils.hasText(path)) {
            return;
        }

        try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            // 处理绝对路径和相对路径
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

                // 构建当前层级的完整路径
                if (current.length() > 0 && !current.toString().endsWith("/")) {
                    current.append("/");
                }
                current.append(part);
                String dir = current.toString();

                // 检查目录是否存在
                try {
                    sftp.stat(dir);
                    // 目录已存在，继续下一层
                } catch (SftpException e) {
                    // 目录不存在，尝试创建
                    if (e.getStatus() == SftpConstants.SSH_FX_NO_SUCH_FILE) {
                        try {
                            sftp.mkdir(dir);
                        } catch (SftpException ex) {
                            // 如果是因为目录已存在（并发情况下可能发生），忽略该异常
                            if (ex.getStatus() != SftpConstants.SSH_FX_FAILURE) {
                                throw ex;
                            }
                            // 再次检查是否真的创建了（防止并发问题）
                            try {
                                sftp.stat(dir);
                            } catch (SftpException statEx) {
                                // 确实没有创建成功，抛出原始异常
                                throw ex;
                            }
                        }
                    } else {
                        // 其他错误直接抛出
                        throw e;
                    }
                }
            }
        }
    }


    // ==================== 【关键】销毁所有资源 ====================
    public static synchronized void destroy() {
        // 关闭所有 Session
        for (LinkedBlockingDeque<ClientSession> pool : SESSION_POOL.values()) {
            ClientSession session;
            while ((session = pool.poll()) != null) {
                safeClose(session);
            }
        }
        SESSION_POOL.clear();

        // 关闭所有 SshClient
        for (SshClient client : CLIENT_CACHE.values()) {
            try {
                if (client.isStarted()) {
                    client.stop();
                }
            } catch (Exception ignored) {
            }
        }
        CLIENT_CACHE.clear();
    }
}