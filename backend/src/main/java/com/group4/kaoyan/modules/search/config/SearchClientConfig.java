// [精读] 所属任务：全文检索（ES 客户端配置）。
// [精读] 作用：按 kaoyan.search.* 创建带超时与可选 Basic Auth 的 RestClient Bean；连接超时 1s、读超时 3s，避免 ES 挂掉时拖慢搜索接口。
package com.group4.kaoyan.modules.search.config;

import com.group4.kaoyan.modules.search.SearchProperties;
import org.apache.http.HttpHost;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.client.CredentialsProvider;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.elasticsearch.client.RestClient;
import org.elasticsearch.client.RestClientBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;

@Configuration
public class SearchClientConfig {

    @Bean(destroyMethod = "close")
    public RestClient searchRestClient(SearchProperties properties) {
        HttpHost[] hosts = Arrays.stream(properties.getUris().split(","))
                .map(String::trim)
                .filter(uri -> !uri.isEmpty())
                .map(HttpHost::create)
                .toArray(HttpHost[]::new);
        RestClientBuilder builder = RestClient.builder(hosts)
                .setRequestConfigCallback(config -> config
                        .setConnectTimeout(properties.getConnectTimeoutMs())
                        .setSocketTimeout(properties.getSocketTimeoutMs()))
                .setHttpClientConfigCallback(http -> {
                    if (properties.getUsername() != null && !properties.getUsername().isBlank()) {
                        CredentialsProvider provider = new BasicCredentialsProvider();
                        provider.setCredentials(AuthScope.ANY, new UsernamePasswordCredentials(
                                properties.getUsername(),
                                properties.getPassword() == null ? "" : properties.getPassword()));
                        http.setDefaultCredentialsProvider(provider);
                    }
                    return http;
                });
        return builder.build();
    }
}
