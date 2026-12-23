package org.farm2.search.es;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.ElasticsearchTransport;
import co.elastic.clients.transport.rest_client.RestClientTransport;
import org.apache.http.HttpHost;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.elasticsearch.client.RestClient;
import org.elasticsearch.client.RestClientBuilder;
import org.springframework.util.StringUtils;

/**
 * 构建 ES 低层 {@link RestClient} 与新 Java Client {@link ElasticsearchClient}。
 *
 * <p>连接模式：
 * <ul>
 *   <li>开发期 HTTP 简单模式：{@code http://localhost:9200}，{@code xpack.security.enabled=false}，
 *       账密留空（与 {@code deploy/es/docker-compose.yml} 一致）。</li>
 *   <li>生产 HTTPS/TLS + basic auth：scheme=https 且填写 username/password 时启用账密；
 *       自签证书的可信配置由部署侧通过 JVM truststore 处理，本类不做"信任所有证书"的危险降级。</li>
 * </ul>
 *
 * <p>参数全部来自 {@code farm2config.xml}（经 FarmParameterInter 读取），引擎切换开关
 * {@code farm2.search.engine} 仍放 application.properties（启动期固定）。
 */
final class EsClientFactory {

    private EsClientFactory() {
    }

    /** ES 连接与超时配置（值对象）。 */
    record Options(String host, int port, String scheme,
                   String username, String password,
                   int connectTimeoutMillis, int socketTimeoutMillis) {

        static Options defaults() {
            return new Options("localhost", 9200, "http", null, null, 3000, 60000);
        }
    }

    static RestClient buildRestClient(Options o) {
        RestClientBuilder builder = RestClient.builder(new HttpHost(o.host(), o.port(), o.scheme()));
        builder.setRequestConfigCallback(rc -> rc
                .setConnectTimeout(o.connectTimeoutMillis())
                .setSocketTimeout(o.socketTimeoutMillis()));

        if (StringUtils.hasText(o.username())) {
            BasicCredentialsProvider creds = new BasicCredentialsProvider();
            creds.setCredentials(AuthScope.ANY,
                    new UsernamePasswordCredentials(o.username(),
                            o.password() == null ? "" : o.password()));
            builder.setHttpClientConfigCallback(hc -> hc.setDefaultCredentialsProvider(creds));
        }
        return builder.build();
    }

    static ElasticsearchClient buildClient(RestClient restClient) {
        // JacksonJsonpMapper 把 _source 映射为 Map<String,Object>，与我们按字段名取值的方式契合；
        // 显式传入 ObjectMapper 时可扩展命名策略，当前用默认即可。
        ElasticsearchTransport transport =
                new RestClientTransport(restClient, new JacksonJsonpMapper());
        return new ElasticsearchClient(transport);
    }
}
