package com.example.sshdsftpclientdemo;

import com.example.sshdsftpclientdemo.util.SshdSftpTemplate;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import javax.annotation.PreDestroy;

@SpringBootApplication
public class SshdSftpClientDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(SshdSftpClientDemoApplication.class, args);
    }


    @PreDestroy
    public void clean() {
        // 关闭所有SshClient
        SshdSftpTemplate.destroy();
    }
}
