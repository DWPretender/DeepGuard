package com.deepguard.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication  // 这是应用程序入口，扫描当前包及子包的Spring组件自动配置Web服务
public class DeepguardServerApplication {
	public static void main(String[] args) {SpringApplication.run(DeepguardServerApplication.class, args);
	}
}
