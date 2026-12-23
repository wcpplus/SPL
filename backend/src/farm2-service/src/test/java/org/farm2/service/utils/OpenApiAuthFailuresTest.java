package org.farm2.service.utils;

import org.farm2.service.utils.OpenApiAuthFailures.Kind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 开放接口鉴权异常分类器单测：钉死固定措辞归类与 "ip" 子串误伤防护。
 */
class OpenApiAuthFailuresTest {

    @Test
    void ipMessages_classifiedAsIpDenied() {
        assertEquals(Kind.IP_DENIED, OpenApiAuthFailures.classify(new RuntimeException("Invalid ip:10.0.0.99")));
        //大小写不敏感
        assertEquals(Kind.IP_DENIED, OpenApiAuthFailures.classify(new RuntimeException("INVALID IP:10.0.0.99")));
        //FarmIpUtils 失败前的事件措辞（含 "user ip" 短语）
        assertEquals(Kind.IP_DENIED,
                OpenApiAuthFailures.classify(new RuntimeException("invalid apiUserKey user ip:10.0.0.9 by 127.0.0.1")));
    }

    @Test
    void tokenMessages_classifiedAsAuthFailed() {
        assertEquals(Kind.AUTH_FAILED,
                OpenApiAuthFailures.classify(new RuntimeException("Invalid token:TOKEN-secret123")));
        //无 Authorization 头的措辞不含 "token"，旧嗅探会误判，现必须正确归鉴权失败
        assertEquals(Kind.AUTH_FAILED,
                OpenApiAuthFailures.classify(new RuntimeException("Missing or invalid Authorization header")));
    }

    @Test
    void ordinaryMessagesContainingIpSubstring_neverMisclassified() {
        //核心回归：这些词都含 "ip" 子串但与 IP 白名单无关
        assertEquals(Kind.GENERIC,
                OpenApiAuthFailures.classify(new RuntimeException("Result had multiple rows for code")));
        assertEquals(Kind.GENERIC,
                OpenApiAuthFailures.classify(new RuntimeException("skip rule not applicable")));
        assertEquals(Kind.GENERIC,
                OpenApiAuthFailures.classify(new RuntimeException("field mapping missing")));
        assertEquals(Kind.GENERIC,
                OpenApiAuthFailures.classify(new RuntimeException("db password=root leaked")));
    }

    @Test
    void nullMessage_doesNotThrowAndFallsBackGeneric() {
        assertEquals(Kind.GENERIC, OpenApiAuthFailures.classify(new RuntimeException()));
        assertEquals(Kind.GENERIC, OpenApiAuthFailures.classify(new RuntimeException(null, null)));
    }
}
