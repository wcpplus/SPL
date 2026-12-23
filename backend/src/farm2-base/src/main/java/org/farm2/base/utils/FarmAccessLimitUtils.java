package org.farm2.base.utils;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAccessLimitException;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.w3c.dom.*;
import org.xml.sax.SAXException;

import jakarta.annotation.PostConstruct;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 访问限流工具类
 * <p>
 * 支持两种限流算法：
 * 1. 令牌桶算法（Token Bucket）：适合平滑限流，允许突发流量
 * 2. 滑动窗口算法（Sliding Window）：严格限制时间窗口内的访问次数
 * </p>
 * <p>
 * 使用示例：
 * <pre>
 * // 检查AI运行限流（基于用户和IP）
 * FarmAccessLimitUtils.checkLimit("ai_run");
 * </pre>
 * </p>
 *
 * @author farm2
 */
@Slf4j
@Component
public class FarmAccessLimitUtils {

    /**
     * 限流配置（scene -> Map<window, maxCount>）
     */
    private static final Map<String, Map<String, Integer>> limitRules = new HashMap<>();

    /**
     * 是否启用限流
     */
    private static boolean enabled = true;

    /**
     * 限流策略
     */
    private static String strategy = "TOKEN_BUCKET";

    /**
     * 令牌桶补充速率（每秒）
     */
    private static double tokenBucketRefillRate = 1.0;

    /**
     * 滑动窗口大小（秒）
     */
    private static int slidingWindowSize = 60;

    /**
     * 是否按用户限流（true:登录用户按用户限流，未登录按IP限流 | false:全部按IP限流）
     */
    private static boolean limitByUser = true;

    /**
     * 豁免用户登录名列表
     */
    private static Set<String> exemptUsers = new HashSet<>();

    /**
     * 令牌桶存储：key -> TokenBucket
     */
    private static final ConcurrentHashMap<String, TokenBucket> tokenBucketMap = new ConcurrentHashMap<>();

    /**
     * 滑动窗口存储：key -> SlidingWindowCounter
     */
    private static final ConcurrentHashMap<String, SlidingWindowCounter> slidingWindowMap = new ConcurrentHashMap<>();

    /**
     * 上次清理时间（用于定期清理）
     */
    private static volatile long lastCleanTime = 0;

    /**
     * 清理间隔（毫秒），每10分钟清理一次
     */
    private static final long CLEAN_INTERVAL = 10 * 60 * 1000;

    public static SseEmitter getErrorEmitter(Exception e) {
        SseEmitter errorEmitter = new SseEmitter(60L * 5 * 1000);
        try {
            // 立即同步发送错误信息，避免异步时序问题
            errorEmitter.send(SseEmitter.event()
                    .name("message") // 使用 message 事件名，与正常消息保持一致
                    .data("<span class='skc_line_error'>系统繁忙：" + e.getMessage() + "</span>"));
            // 发送完立即关闭
            errorEmitter.complete();
        } catch (IOException ex) {
            log.warn("发送初始化错误失败", ex);
            errorEmitter.completeWithError(ex);
        }
        return errorEmitter;
    }

    /**
     * 初始化配置（从XML文件加载）
     */
    @PostConstruct
    public void init() {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("config/accessLimit.xml")) {
            if (is != null) {
                loadXmlConfig(is);
                log.info("访问限流工具初始化完成 - 启用:{}, 策略:{}, 规则数:{}",
                        enabled, strategy, limitRules.size());
            } else {
                log.warn("未找到config/accessLimit.xml配置文件，使用默认配置");
            }
        } catch (Exception e) {
            log.error("加载accessLimit.xml失败", e);
        }
    }

    /**
     * 从XML加载配置
     */
    private void loadXmlConfig(InputStream inputStream) throws ParserConfigurationException, IOException, SAXException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        DocumentBuilder builder = factory.newDocumentBuilder();
        Document doc = builder.parse(inputStream);
        doc.getDocumentElement().normalize();

        // 解析全局配置
        Element globalElement = getElementByTagName(doc, "global");
        if (globalElement != null) {
            enabled = getBooleanValue(globalElement, "enabled", true);
            strategy = getStringValue(globalElement, "strategy", "TOKEN_BUCKET");
            tokenBucketRefillRate = getDoubleValue(globalElement, "token-bucket-refill-rate", 1.0);
            slidingWindowSize = getIntValue(globalElement, "sliding-window-size", 60);
            limitByUser = getBooleanValue(globalElement, "limit-by-user", true);
            
            // 解析豁免用户列表
            String exemptUsersStr = getStringValue(globalElement, "exempt-users", "");
            if (StringUtils.isNotBlank(exemptUsersStr)) {
                String[] users = exemptUsersStr.split(",");
                for (String user : users) {
                    String trimmedUser = user.trim();
                    if (StringUtils.isNotBlank(trimmedUser)) {
                        exemptUsers.add(trimmedUser);
                    }
                }
                log.info("加载豁免用户列表 - 用户数:{}", exemptUsers.size());
            }
        }

        // 解析限流规则
        Element rulesElement = getElementByTagName(doc, "rules");
        if (rulesElement != null) {
            NodeList ruleNodes = rulesElement.getElementsByTagName("rule");
            for (int i = 0; i < ruleNodes.getLength(); i++) {
                Element ruleElement = (Element) ruleNodes.item(i);
                String scene = ruleElement.getAttribute("scene");

                if (StringUtils.isBlank(scene)) {
                    log.warn("跳过无效的限流规则配置（缺少scene属性）");
                    continue;
                }

                Map<String, Integer> sceneLimits = new HashMap<>();
                NodeList limitNodes = ruleElement.getElementsByTagName("limit");

                for (int j = 0; j < limitNodes.getLength(); j++) {
                    Element limitElement = (Element) limitNodes.item(j);
                    String window = limitElement.getAttribute("window");
                    int max = Integer.parseInt(limitElement.getAttribute("max"));

                    if (StringUtils.isNotBlank(window) && max > 0) {
                        sceneLimits.put(window, max);
                    } else if (max <= 0) {
                        log.warn("限流规则配置无效 - scene:{}, window:{}, max:{} (max必须大于0)",
                                scene, window, max);
                    }
                }

                if (!sceneLimits.isEmpty()) {
                    limitRules.put(scene, sceneLimits);
                    log.info("加载限流规则 - scene:{}, 规则:{}", scene, sceneLimits);
                } else {
                    log.warn("限流规则 {} 没有有效的limit配置，将被忽略", scene);
                }
            }
        }
    }

    /**
     * 获取元素值
     */
    private Element getElementByTagName(Document doc, String tagName) {
        NodeList nodeList = doc.getElementsByTagName(tagName);
        return nodeList.getLength() > 0 ? (Element) nodeList.item(0) : null;
    }

    private String getStringValue(Element parent, String tagName, String defaultValue) {
        NodeList nodeList = parent.getElementsByTagName(tagName);
        if (nodeList.getLength() > 0) {
            return nodeList.item(0).getTextContent().trim();
        }
        return defaultValue;
    }

    private boolean getBooleanValue(Element parent, String tagName, boolean defaultValue) {
        String value = getStringValue(parent, tagName, String.valueOf(defaultValue));
        return Boolean.parseBoolean(value);
    }

    private int getIntValue(Element parent, String tagName, int defaultValue) {
        String value = getStringValue(parent, tagName, String.valueOf(defaultValue));
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private double getDoubleValue(Element parent, String tagName, double defaultValue) {
        String value = getStringValue(parent, tagName, String.valueOf(defaultValue));
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * 检查限流（基于当前用户和IP）
     *
     * @param scene 限流场景（如：ai_run, login, upload）
     * @throws RuntimeException 如果超过限流阈值
     */
    public static void checkLimit(String scene, String userKey) {
        if (!enabled) {
            return;
        }
        
        // 检查是否为豁免用户
        if (StringUtils.isNotBlank(userKey) && exemptUsers.contains(userKey)) {
            log.debug("用户 {} 在豁免列表中，跳过限流检查", userKey);
            return;
        }
        
        // 定期清理过期数据（避免内存泄漏）
        cleanExpiredDataIfNeeded();
        String ip = FarmUserContextLoader.getIp();
        
        // 根据配置决定限流方式
        if (limitByUser) {
            // 按用户限流模式：登录用户按用户限流，未登录按IP限流
            if (StringUtils.isNotBlank(userKey)) {
                checkLimitByKey(scene + "_user_" + userKey, scene);
            } else if (StringUtils.isNotBlank(ip)) {
                checkLimitByKey(scene + "_ip_" + ip, scene);
            }
        } else {
            // 全部按IP限流模式：无论是否登录，都按IP限流
            if (StringUtils.isNotBlank(ip)) {
                checkLimitByKey(scene + "_ip_" + ip, scene);
            }
        }
    }

    /**
     * 检查限流（基于指定key）
     *
     * @param key         限流唯一标识（如：ai_run_user_admin）
     * @param configScene 配置中的场景名称（如：ai_run）
     * @throws RuntimeException 如果超过限流阈值
     */
    public static void checkLimitByKey(String key, String configScene) {
        if (!enabled) {
            return;
        }

        if (StringUtils.isBlank(key) || StringUtils.isBlank(configScene)) {
            log.warn("限流检查参数为空 - key:{}, scene:{}", key, configScene);
            return;
        }

        // 根据策略选择限流算法
        if ("SLIDING_WINDOW".equalsIgnoreCase(strategy)) {
            checkSlidingWindowLimit(key, configScene);
        } else {
            checkTokenBucketLimit(key, configScene);
        }
    }

    /**
     * 令牌桶限流检查
     *
     * @param key         限流key
     * @param configScene 配置场景
     */
    private static void checkTokenBucketLimit(String key, String configScene) {
        // 获取小时限流配置
        int hourMax = getIntConfig(configScene, "hour", 0);
        if (hourMax > 0) {
            TokenBucket hourBucket = tokenBucketMap.computeIfAbsent(key + "_hour",
                    k -> new TokenBucket(hourMax, hourMax / 3600.0)); // 每小时补充hourMax个令牌

            if (!hourBucket.tryConsume(1)) {
                String msg = String.format("访问频率过高（小时限制：%d次/小时），请稍后再试", hourMax);
                log.warn("限流触发 - key:{}, 场景:{}, 消息:{}", key, configScene, msg);
                throw new FarmAccessLimitException(msg);
            }
        }

        // 获取分钟限流配置
        int minuteMax = getIntConfig(configScene, "minute", 0);
        if (minuteMax > 0) {
            TokenBucket minuteBucket = tokenBucketMap.computeIfAbsent(key + "_minute",
                    k -> new TokenBucket(minuteMax, minuteMax / 60.0)); // 每分钟补充minuteMax个令牌

            if (!minuteBucket.tryConsume(1)) {
                String msg = String.format("访问频率过高（分钟限制：%d次/分钟），请稍后再试", minuteMax);
                log.warn("限流触发 - key:{}, 场景:{}, 消息:{}", key, configScene, msg);
                throw new FarmAccessLimitException(msg);
            }
        }
    }

    /**
     * 滑动窗口限流检查
     *
     * @param key         限流key
     * @param configScene 配置场景
     */
    private static void checkSlidingWindowLimit(String key, String configScene) {
        long now = System.currentTimeMillis();

        // 获取小时限流配置
        int hourMax = getIntConfig(configScene, "hour", 0);
        if (hourMax > 0) {
            SlidingWindowCounter hourCounter = slidingWindowMap.computeIfAbsent(key + "_hour",
                    k -> new SlidingWindowCounter(3600 * 1000)); // 1小时窗口

            // 先判断再记录，避免竞态条件
            int currentCount = hourCounter.getCount(now);
            if (currentCount >= hourMax) {
                String msg = String.format("访问频率过高（小时限制：%d次/小时），请稍后再试", hourMax);
                log.warn("限流触发 - key:{}, 场景:{}, 消息:{}", key, configScene, msg);
                throw new FarmAccessLimitException(msg);
            }
            hourCounter.record(now);
        }

        // 获取分钟限流配置
        int minuteMax = getIntConfig(configScene, "minute", 0);
        if (minuteMax > 0) {
            SlidingWindowCounter minuteCounter = slidingWindowMap.computeIfAbsent(key + "_minute",
                    k -> new SlidingWindowCounter(60 * 1000)); // 1分钟窗口

            // 先判断再记录，避免竞态条件
            int currentCount = minuteCounter.getCount(now);
            if (currentCount >= minuteMax) {
                String msg = String.format("访问频率过高（分钟限制：%d次/分钟），请稍后再试", minuteMax);
                log.warn("限流触发 - key:{}, 场景:{}, 消息:{}", key, configScene, msg);
                throw new FarmAccessLimitException(msg);
            }
            minuteCounter.record(now);
        }
    }

    /**
     * 获取整数配置值
     *
     * @param configScene  配置场景
     * @param window       时间窗口（minute/hour/day）
     * @param defaultValue 默认值
     * @return 配置值
     */
    private static int getIntConfig(String configScene, String window, int defaultValue) {
        Map<String, Integer> sceneLimits = limitRules.get(configScene);
        if (sceneLimits == null) {
            log.debug("限流配置不存在 - configScene:{}, window:{}", configScene, window);
            return defaultValue;
        }
        int value = sceneLimits.getOrDefault(window, defaultValue);
        log.debug("获取限流配置 - configScene:{}, window:{}, value:{}", configScene, window, value);
        return value;
    }

    /**
     * 清理过期的限流数据（定期调用，避免内存泄漏）
     */
    public static void cleanExpiredData() {
        long now = System.currentTimeMillis();
        long expireTime = 24 * 60 * 60 * 1000; // 24小时

        // 清理滑动窗口数据
        slidingWindowMap.entrySet().removeIf(entry -> {
            entry.getValue().cleanExpired(now - expireTime);
            return entry.getValue().isEmpty();
        });

        // 清理长时间未使用的令牌桶
        tokenBucketMap.entrySet().removeIf(entry -> {
            return entry.getValue().getLastAccessTime() < now - expireTime;
        });

        log.debug("限流数据清理完成 - 令牌桶:{}, 滑动窗口:{}", tokenBucketMap.size(), slidingWindowMap.size());
    }

    /**
     * 根据需要清理过期数据（在checkLimit时调用）
     */
    private static void cleanExpiredDataIfNeeded() {
        long now = System.currentTimeMillis();
        if (now - lastCleanTime > CLEAN_INTERVAL) {
            synchronized (FarmAccessLimitUtils.class) {
                // 双重检查锁定
                if (now - lastCleanTime > CLEAN_INTERVAL) {
                    cleanExpiredData();
                    lastCleanTime = now;
                }
            }
        }
    }

    /**
     * 令牌桶实现
     */
    private static class TokenBucket {
        private final int maxTokens;
        private final double refillRate; // 每秒补充的令牌数
        private double currentTokens;
        private long lastRefillTime;
        private volatile long lastAccessTime;

        public TokenBucket(int maxTokens, double refillRate) {
            this.maxTokens = maxTokens;
            this.refillRate = refillRate;
            this.currentTokens = maxTokens;
            this.lastRefillTime = System.currentTimeMillis();
            this.lastAccessTime = System.currentTimeMillis();
        }

        public synchronized boolean tryConsume(int tokens) {
            refill();
            lastAccessTime = System.currentTimeMillis();

            if (currentTokens >= tokens) {
                currentTokens -= tokens;
                return true;
            }
            return false;
        }

        private void refill() {
            long now = System.currentTimeMillis();
            long timePassed = now - lastRefillTime;
            double tokensToAdd = timePassed * refillRate / 1000.0;
            currentTokens = Math.min(maxTokens, currentTokens + tokensToAdd);
            lastRefillTime = now;
        }

        public long getLastAccessTime() {
            return lastAccessTime;
        }
    }

    /**
     * 滑动窗口计数器实现（优化版）
     */
    private static class SlidingWindowCounter {
        private final long windowSizeMillis;
        private final ConcurrentHashMap<Long, AtomicInteger> buckets = new ConcurrentHashMap<>();
        private volatile long lastCleanTime;

        public SlidingWindowCounter(long windowSizeMillis) {
            this.windowSizeMillis = windowSizeMillis;
            this.lastCleanTime = System.currentTimeMillis();
        }

        public void record(long timestamp) {
            long bucketKey = getBucketKey(timestamp);
            buckets.computeIfAbsent(bucketKey, k -> new AtomicInteger(0)).incrementAndGet();

            // 定期清理过期bucket（每10秒清理一次，减少遍历开销）
            long now = System.currentTimeMillis();
            if (now - lastCleanTime > 10000) {
                cleanExpired(now - windowSizeMillis);
                lastCleanTime = now;
            }
        }

        public int getCount(long timestamp) {
            long currentBucket = getBucketKey(timestamp);
            long minBucket = getBucketKey(timestamp - windowSizeMillis);

            int count = 0;
            for (Map.Entry<Long, AtomicInteger> entry : buckets.entrySet()) {
                if (entry.getKey() >= minBucket && entry.getKey() <= currentBucket) {
                    count += entry.getValue().get();
                }
            }
            return count;
        }

        public void cleanExpired(long expireBefore) {
            long minBucket = getBucketKey(expireBefore);
            buckets.keySet().removeIf(key -> key < minBucket);
        }

        public boolean isEmpty() {
            return buckets.isEmpty();
        }

        private long getBucketKey(long timestamp) {
            // 使用1秒作为bucket粒度
            return timestamp / 1000;
        }
    }
}
