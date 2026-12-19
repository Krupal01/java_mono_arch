package com.arc.java_architecture.configure;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.core.task.VirtualThreadTaskExecutor;

@Configuration
@EnableAsync
@EnableScheduling
public class AsyncExecutionConfiguration {

    @Bean("applicationTaskExecutor")
    AsyncTaskExecutor applicationTaskExecutor() {
        return new VirtualThreadTaskExecutor("java-architecture-");
    }
}
