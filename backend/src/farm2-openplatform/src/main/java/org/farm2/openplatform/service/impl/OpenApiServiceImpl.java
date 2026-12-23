package org.farm2.openplatform.service.impl;

import jakarta.annotation.PostConstruct;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.openplatform.api.OpenApiDataHandle;
import org.farm2.openplatform.api.OpenApiServiceInter;
import org.farm2.openplatform.channel.TpChannel;
import org.farm2.openplatform.dto.TpCheckin;
import org.farm2.openplatform.dto.TpOrg;
import org.farm2.openplatform.dto.TpResult;
import org.farm2.openplatform.dto.TpTimeWindow;
import org.farm2.openplatform.dto.TpUser;
import org.farm2.openplatform.enums.TpSource;
import org.farm2.openplatform.support.TpTimes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 开放平台接入层核心服务
 * <p>
 * 职责：
 * <ul>
 *     <li>按渠道路由到 {@link TpChannel}（钉钉/企微），对外口径一致，调用方无渠道分支；</li>
 *     <li>分页在渠道实现内闭环，对外只暴露完整列表（无游标、无 nextPage）；</li>
 *     <li>取到数据后回调所有已注册的 {@link OpenApiDataHandle}（主出口），并发出打卡事件（辅出口）。</li>
 * </ul>
 * 本服务<b>零业务落库</b>：取到数据交调用方处理；<b>不做定时调度</b>（调度在调用方，当前为 farm2-hr）。
 *
 * @author farm2-openplatform
 */
@Service
public class OpenApiServiceImpl implements OpenApiServiceInter {

    private static final Logger log = LoggerFactory.getLogger(OpenApiServiceImpl.class);

    @Autowired
    private List<TpChannel> channelList;
    /**
     * 容器内所有处理器 Bean（无处理器时为 null），启动时自动注册
     */
    @Autowired(required = false)
    private List<OpenApiDataHandle> handlerBeans;

    /**
     * 渠道路由表
     */
    private final Map<TpSource, TpChannel> channels = new EnumMap<>(TpSource.class);

    /**
     * 已注册的数据处理器
     */
    private final List<OpenApiDataHandle> handlers = new CopyOnWriteArrayList<>();

    @PostConstruct
    public void initChannels() {
        for (TpChannel channel : channelList) {
            TpChannel old = channels.put(channel.source(), channel);
            if (old != null) {
                log.warn("[开放平台] 渠道[{}]存在重复实现，后装配的[{}]生效",
                        channel.source(), channel.getClass().getSimpleName());
            }
        }
        log.info("[开放平台] 已装配渠道：{}", channels.keySet());
        //自动注册容器内所有处理器 Bean（registerHandler 自带去重，运行期动态注册仍可用）
        if (handlerBeans != null) {
            handlerBeans.forEach(this::registerHandler);
        }
    }

    @Override
    public TpResult<TpOrg> listOrgs(TpSource src) {
        TpChannel channel = enabledChannel(src);
        if (channel == null) {
            return TpResult.empty();
        }
        long start = System.currentTimeMillis();
        List<TpOrg> orgs = channel.listOrgs();
        dispatchOrgs(src, orgs);
        log.info("[开放平台] {} 机构全量拉取完成：{} 条，耗时 {}ms",
                src.name(), orgs.size(), System.currentTimeMillis() - start);
        return TpResult.of(orgs);
    }

    @Override
    public TpResult<TpUser> listUsers(TpSource src) {
        TpChannel channel = enabledChannel(src);
        if (channel == null) {
            return TpResult.empty();
        }
        long start = System.currentTimeMillis();
        List<TpUser> users = channel.listUsers();
        dispatchUsers(src, users);
        log.info("[开放平台] {} 人员全量拉取完成：{} 条，耗时 {}ms",
                src.name(), users.size(), System.currentTimeMillis() - start);
        return TpResult.of(users);
    }

    @Override
    public TpResult<TpCheckin> listCheckins(TpSource src, TpTimeWindow window) {
        TpChannel channel = enabledChannel(src);
        if (channel == null) {
            return TpResult.empty();
        }
        if (window == null || !window.isValid()) {
            log.warn("[开放平台] {} 打卡时间窗非法，已忽略本次拉取", src.name());
            return TpResult.empty();
        }
        long start = System.currentTimeMillis();
        List<TpCheckin> records = channel.listCheckins(window);
        dispatchCheckins(src, records);
        emitCheckinEvent(src, records.size(), window);
        log.info("[开放平台] {} 打卡流水拉取完成：{} 条，窗口 {}~{}，耗时 {}ms",
                src.name(), records.size(), TpTimes.format(window.getFrom()), TpTimes.format(window.getTo()),
                System.currentTimeMillis() - start);
        return TpResult.of(records);
    }

    @Override
    public void registerHandler(OpenApiDataHandle handler) {
        if (handler == null) {
            return;
        }
        if (handlers.contains(handler)) {
            return;
        }
        handlers.add(handler);
        log.info("[开放平台] 已注册数据处理器：{}", handler.getClass().getSimpleName());
    }

    @Override
    public void unregisterHandler(OpenApiDataHandle handler) {
        if (handler == null) {
            return;
        }
        if (handlers.remove(handler)) {
            log.info("[开放平台] 已注销数据处理器：{}", handler.getClass().getSimpleName());
        }
    }

    /**
     * 取已启用的渠道（未启用返回 null）
     *
     * @param src 渠道
     * @return 渠道实现，未装配或未启用返回 null
     */
    private TpChannel enabledChannel(TpSource src) {
        if (src == null) {
            return null;
        }
        TpChannel channel = channels.get(src);
        if (channel == null) {
            log.warn("[开放平台] 渠道[{}]未装配", src.name());
            return null;
        }
        if (!channel.enabled()) {
            log.info("[开放平台] 渠道[{}]未启用，跳过本次拉取", src.name());
            return null;
        }
        return channel;
    }

    /**
     * 分发机构数据
     *
     * @param src  渠道
     * @param orgs 机构列表
     */
    private void dispatchOrgs(TpSource src, List<TpOrg> orgs) {
        for (OpenApiDataHandle handler : handlers) {
            try {
                handler.onOrgs(src, orgs);
            } catch (Exception e) {
                log.error("[开放平台] 处理器[{}]处理机构数据异常", handler.getClass().getSimpleName(), e);
            }
        }
    }

    /**
     * 分发人员数据
     *
     * @param src   渠道
     * @param users 人员列表
     */
    private void dispatchUsers(TpSource src, List<TpUser> users) {
        for (OpenApiDataHandle handler : handlers) {
            try {
                handler.onUsers(src, users);
            } catch (Exception e) {
                log.error("[开放平台] 处理器[{}]处理人员数据异常", handler.getClass().getSimpleName(), e);
            }
        }
    }

    /**
     * 分发打卡流水
     * <p>
     * 打卡落库是同步的最终目的，<b>不允许静默失败</b>：处理器异常在此汇总后上抛，
     * 由调用方（如考勤同步）写入渠道摘要，否则会出现「接口拉到 N 条、业务表 0 行、日志只在控制台」的假成功。
     *
     * @param src     渠道
     * @param records 打卡流水
     */
    private void dispatchCheckins(TpSource src, List<TpCheckin> records) {
        List<String> errors = new ArrayList<>();
        for (OpenApiDataHandle handler : handlers) {
            try {
                handler.onCheckins(src, records);
            } catch (Exception e) {
                log.error("[开放平台] 处理器[{}]处理打卡流水异常", handler.getClass().getSimpleName(), e);
                //带上根因首帧：摘要直接给出抛出位置（含依赖库内部），免去翻控制台日志
                errors.add(handler.getClass().getSimpleName() + "：" + e.getMessage() + " @ " + rootFrame(e));
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalStateException("打卡流水落库失败（已拉取 " + records.size() + " 条）："
                    + String.join("；", errors));
        }
    }

    /**
     * 取异常根因的首个堆栈帧
     *
     * @param e 异常
     * @return 形如 org.xxx.Clazz.method(Clazz.java:123)，无堆栈返回 ?
     */
    private static String rootFrame(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        StackTraceElement[] frames = root.getStackTrace();
        return frames.length == 0 ? "?" : frames[0].toString();
    }

    /**
     * 发出打卡事件（辅助出口；主出口是 OpenApiDataHandle 回调）
     *
     * @param src    渠道
     * @param count  条数
     * @param window 时间窗
     */
    private void emitCheckinEvent(TpSource src, int count, TpTimeWindow window) {
        try {
            Farm2Events.builder(F2EObjectT.OPEN_PLATFORM, src.name(), F2EActionT.CHECKIN)
                    .subject(src.getTitle() + "·打卡流水同步")
                    .content("渠道[" + src.name() + "]打卡流水 " + count + " 条")
                    .text("source", src.name())
                    .number("count", count)
                    .date("window_from", TpTimes.format(window.getFrom()))
                    .date("window_to", TpTimes.format(window.getTo()))
                    .emit();
        } catch (Exception e) {
            //事件是辅助出口，失败不影响主流程
            log.warn("[开放平台] 发出打卡事件失败：{}", e.getMessage());
        }
    }
}
