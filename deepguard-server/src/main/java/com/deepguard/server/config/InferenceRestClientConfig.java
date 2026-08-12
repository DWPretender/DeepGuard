package com.deepguard.server.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class InferenceRestClientConfig {

    /**
     * 使用 Apache HttpClient 5 作为底层同步 HTTP 客户端。
     *
     * 避免继续使用之前出现 multipart 兼容问题的
     * JDK HttpClient 请求工厂。
     */
    @Bean
    public HttpComponentsClientHttpRequestFactory
    inferenceRequestFactory() {

        HttpComponentsClientHttpRequestFactory requestFactory =
                new HttpComponentsClientHttpRequestFactory();

        /*
         * 从连接池获取连接的最长等待时间。
         */
        requestFactory.setConnectionRequestTimeout(
                Duration.ofSeconds(10)
        );

        /*
         * 模型首次加载可能较慢，因此给予较长响应时间。
         */
        requestFactory.setReadTimeout(
                Duration.ofMinutes(2)
        );

        return requestFactory;
    }

    /**
     * 专门用于调用 FastAPI 推理服务的 RestClient。
     */
    @Bean
    public RestClient inferenceRestClient(
            RestClient.Builder restClientBuilder,
            @Qualifier("inferenceRequestFactory")
            HttpComponentsClientHttpRequestFactory requestFactory,
            @Value("${deepguard.inference.base-url}")
            String inferenceBaseUrl
    ) {
        return restClientBuilder.clone().baseUrl(inferenceBaseUrl).requestFactory(requestFactory).build();
    }
}