package com.example.sshdsftpclientdemo;

import com.example.sshdsftpclientdemo.util.*;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Slf4j
class SshdSftpClientDemoApplicationTests {

    @Test
    public void testBatchUpload() throws Exception {
        ThreadPoolTaskExecutor threadPoolTaskExecutor = CommUtil.asyncExecutor(10, 20, 100, "async-thread-");
        try {
            CompletableFuture<Void>[] completableFutures = new CompletableFuture[100];
            String remotePath = "/root/file/20250624/" + UUID.randomUUID() + "/" + UUID.randomUUID() + "/" + UUID.randomUUID();
            for (int i = 0; i < 100; i++) {
                completableFutures[i] = CompletableFuture.runAsync(() -> testFile(remotePath), threadPoolTaskExecutor);
            }
            CompletableFuture.allOf(completableFutures).join();
            SshdSftpTemplate.destroy();
        } finally {
            threadPoolTaskExecutor.shutdown();
        }
    }

    private void testFile(String remotePath) {
        FileArgsReq fileArgsReq = new FileArgsReq();
        fileArgsReq.setFileType(FtpTypeEnum.SFTP.getName());
        fileArgsReq.setSourceFilePath("D:\\WindowsKu\\Desktop\\");
        fileArgsReq.setSourceFileName("application.yml");
        fileArgsReq.setTargetFilePath(remotePath);
        fileArgsReq.setTargetFileName(UUID.randomUUID() + ".txt");
        fileArgsReq.setFileHost("127.0.0.1");
        fileArgsReq.setFilePort("22222");
        fileArgsReq.setUsername("root");
        fileArgsReq.setPassword("123456");
        fileArgsReq.setTimeout("30");
        fileArgsReq.setDeccryflag(false);
        FileArgsResult fileArgsResult = FileUtil.uploadFile(fileArgsReq);
        log.info("{}", fileArgsResult);
        if (!fileArgsResult.getResult()) {
            log.error("上传文件失败");
        }
    }


    @Test
    public void testUpload() throws Exception {
        FileArgsReq fileArgsReq = new FileArgsReq();
        fileArgsReq.setFileType(FtpTypeEnum.SFTP.getName());
        fileArgsReq.setSourceFilePath("D:\\WindowsKu\\Desktop\\");
        fileArgsReq.setSourceFileName("application.yml");
        fileArgsReq.setTargetFilePath("/root/file/20250702/");
        fileArgsReq.setTargetFileName(UUID.randomUUID() + ".txt");
        fileArgsReq.setFileHost("127.0.0.1");
        fileArgsReq.setFilePort("22222");
        fileArgsReq.setUsername("root");
        fileArgsReq.setPassword("123456");
        fileArgsReq.setTimeout("30");
        fileArgsReq.setDeccryflag(false);
        SshdSftpTemplate.upload(fileArgsReq);
        SshdSftpTemplate.destroy();
    }

    @Test
    public void testDownload() throws Exception {
        FileArgsReq fileArgsReq = new FileArgsReq();
        fileArgsReq.setFileType(FtpTypeEnum.SFTP.getName());
        fileArgsReq.setSourceFilePath("/root/file");
        fileArgsReq.setSourceFileName("test.txt");
        fileArgsReq.setTargetFilePath("D:\\WindowsKu\\Desktop\\");
        fileArgsReq.setTargetFileName(UUID.randomUUID() + ".txt");
        fileArgsReq.setFileHost("127.0.0.1");
        fileArgsReq.setFilePort("22222");
        fileArgsReq.setUsername("root");
        fileArgsReq.setPassword("123456");
        fileArgsReq.setTimeout("30");
        fileArgsReq.setDeccryflag(false);
        SshdSftpTemplate.download(fileArgsReq);
        SshdSftpTemplate.destroy();
    }

}
