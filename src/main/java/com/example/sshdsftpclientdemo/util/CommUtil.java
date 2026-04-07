package com.example.sshdsftpclientdemo.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 *
 * @author cuijie
 * @date 2026/4/7 17:07
 */
@Slf4j
public class CommUtil {
    public static ThreadPoolTaskExecutor asyncExecutor(int corePoolSize, int maxPoolSize, int queueCapacity, String threadNamePrefix) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.initialize();
        log.info("init {} corePoolSize:[{}],maxPoolSize:[{}],queueCapacity:[{}]", threadNamePrefix, corePoolSize, maxPoolSize, queueCapacity);
        return executor;
    }
}
