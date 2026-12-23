package org.farm2.openplatform.support;

import org.farm2.openplatform.enums.TpSource;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * 渠道 access_token 缓存（单机）
 * <p>
 * token 只进内存缓存（ehcache），<b>不落业务库</b>（模块零业务落库约束）。
 * <ul>
 *     <li>缓存 TTL 115 分钟：企微/钉钉 token 有效期 7200 秒，提前 5 分钟刷新；</li>
 *     <li>JVM 内 ReentrantLock 保证同一渠道并发取 token 时只发一次请求（单机足够，不做分布式锁）；</li>
 *     <li>渠道返回 token 失效类错误时调用 {@link #invalidate} 强制失效并重取一次。</li>
 * </ul>
 *
 * @author farm2-openplatform
 */
@Component
public class TpTokenCache {

    private static final Logger log = LoggerFactory.getLogger(TpTokenCache.class);

    /**
     * 缓存键前缀
     */
    private static final String KEY_PREFIX = "openapi:token:";

    /**
     * 刷新锁（单机串行）
     */
    private final ReentrantLock refreshLock = new ReentrantLock();

    /**
     * 取 token（缓存优先）
     *
     * @param src    渠道
     * @param loader 缓存未命中时的加载动作
     * @return access_token
     */
    public String get(TpSource src, Supplier<String> loader) {
        String key = KEY_PREFIX + src.name();
        String cached = read(key);
        if (cached != null) {
            return cached;
        }
        refreshLock.lock();
        try {
            //双检：可能在等锁期间被其它线程刷新
            cached = read(key);
            if (cached != null) {
                return cached;
            }
            String token = loader.get();
            if (token != null && !token.isBlank()) {
                FarmCaches.getInstance().putCacheData(key, token, FarmCacheKeys.OPEN_PLATFORM_TOKEN);
                log.info("[开放平台] {} access_token 已刷新并缓存", src.name());
            }
            return token;
        } finally {
            refreshLock.unlock();
        }
    }

    /**
     * 强制失效（渠道返回 token 失效错误时调用）
     *
     * @param src 渠道
     */
    public void invalidate(TpSource src) {
        String key = KEY_PREFIX + src.name();
        FarmCaches.getInstance().removeCacheData(key, FarmCacheKeys.OPEN_PLATFORM_TOKEN);
        log.warn("[开放平台] {} access_token 已失效并从缓存移除", src.name());
    }

    /**
     * 读缓存
     *
     * @param key 缓存键
     * @return 值，未命中返回 null
     */
    private String read(String key) {
        return FarmCaches.getInstance().getCacheData(key, FarmCacheKeys.OPEN_PLATFORM_TOKEN);
    }
}
