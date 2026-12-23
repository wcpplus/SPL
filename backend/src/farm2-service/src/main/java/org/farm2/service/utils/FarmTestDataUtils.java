package org.farm2.service.utils;

import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.dto.web.WebTypeDto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class FarmTestDataUtils {


    /**
     * 返回随机文章标题
     *
     * @return
     */
    public static String getTitle() {
        // 随机选择一个标题
        Random random = new Random();
        String selectedTitle = titles[random.nextInt(titles.length)];
        // 生成5位随机数
        int randomNumber = 10000 + random.nextInt(90000);
        // 返回组合后的标题
        return selectedTitle + randomNumber;
    }

    public static String getHtml() {
        // 随机选择一个标题
        Random random = new Random();
        String selectedTitle = htmls[random.nextInt(htmls.length)];

        // 返回组合后的标题
        return selectedTitle;
    }

    private static String[] titles = {
            "农业科技新进展", "农场生活趣事", "有机蔬菜种植技巧", "现代农业机械化",
            "农村创业故事", "生态农业前景", "智慧农业展望", "农作物病虫害防治",
            "农民增收新途径", "绿色食品的未来", "农技推广新模式", "农田灌溉新技术",
            "农业与环境保护", "农产品市场分析", "农业政策解读", "农村电商发展",
            "畜牧养殖技术", "农业可持续发展", "农用无人机应用", "农业大数据应用",

            "智慧温室种植技术", "新型农业合作社模式", "生态果园管理方法", "农业物联网应用",
            "农村青年创业案例", "农业科技创新成果", "农产品加工新趋势", "农业金融服务",
            "农业劳动力转移分析", "农业旅游发展现状", "农业节水灌溉技术", "农业废弃物处理",
            "农业生物技术进展", "农业品牌建设", "农产品物流优化", "农业供应链管理",
            "农业保险制度", "农业补贴政策解析", "农村土地制度改革", "农业碳排放管理",

            "农业遥感监测技术", "智能灌溉系统设计", "农业机器人应用", "农业区块链溯源",
            "农业电商新模式", "农业短视频推广", "农业直播带货趋势", "农产品跨境电商",
            "农业绿色金融探索", "农业碳中和实践", "农业人工智能应用", "农业数字孪生技术",
            "农业气象服务系统", "农业病虫害预警", "农业节水灌溉工程", "农业土壤修复技术",

            "农业生态补偿机制", "农业多功能性发展", "农业文化遗产保护", "农业与乡村振兴",
            "农业扶贫模式分析", "农业产业融合发展", "农业标准化生产", "农业质量安全管理",
            "农业绿色生产方式", "农业碳足迹评估", "农业碳交易市场", "农业碳汇开发",
            "农业数字化转型", "农业智能装备应用", "农业遥感数据应用", "农业气象灾害防控"
    };

    private static String[] htmls = {
            "<p>农业科技不断进步，助力农民提高产量，降低资源浪费。</p><p>新技术如智能传感器和AI分析工具正在改变传统耕作方式，为农业现代化提供强大支持。</p>",

            "<p>农场生活充满乐趣，每天与大自然亲密接触，收获满满幸福。</p><p>清晨喂养家禽，午后田间劳作，夜晚看星空，日子简单却充实。</p>",

            "<p>有机蔬菜种植注重自然生态，避免化学农药，健康又环保。</p><p>通过轮作和堆肥提升土壤肥力，是可持续农业的重要实践方式。</p>",

            "<p>现代农业机械化大幅提升效率，节省人力，提高生产水平。</p><p>从播种机到自动收割机，机械正在逐步替代传统手工操作。</p>",

            "<p>农村创业故事激励人心，展现新时代农民的奋斗与梦想。</p><p>年轻人返乡创业，发展特色农业，带动村民共同致富。</p>",

            "<p>生态农业前景广阔，兼顾经济发展与生态保护。</p><p>推广循环农业和生物防治技术，有助于实现农业绿色转型。</p>",

            "<p>智慧农业展望未来，物联网与大数据将改变传统农业模式。</p><p>通过远程监控和数据分析，实现精准管理，提高作物产量。</p>",

            "<p>农作物病虫害防治需科学管理，结合生物与物理方法更有效。</p><p>引入天敌昆虫和使用诱虫灯，可显著减少农药使用。</p>",

            "<p>农民增收新途径不断涌现，如乡村旅游和特色种植。</p><p>结合当地资源发展产业，是实现乡村振兴的重要方式。</p>",

            "<p>绿色食品需求增长，未来市场潜力巨大。</p><p>消费者越来越关注健康饮食，推动绿色有机产品快速发展。</p>",

            "<p>农技推广新模式兴起，线上线下结合，服务更加高效。</p><p>通过短视频和直播平台，农民可以快速学习最新农业技术。</p>",

            "<p>农田灌溉新技术如滴灌，节水又高效，适合干旱地区。</p><p>智能灌溉系统可根据土壤湿度自动调节水量，提升水资源利用率。</p>",

            "<p>农业与环境保护相辅相成，可持续发展是关键。</p><p>减少化肥使用、保护水源地，是农业绿色发展的必由之路。</p>",

            "<p>农产品市场分析显示，高品质与品牌化成为竞争关键。</p><p>打造区域特色品牌，有助于提升产品附加值和市场占有率。</p>",

            "<p>农业政策解读帮助农民更好地把握发展方向与扶持机会。</p><p>了解补贴政策和贷款优惠，有助于农户科学规划生产。</p>",

            "<p>农村电商发展迅速，打通农产品销售渠道，助力乡村振兴。</p><p>直播带货和社区团购为农产品销售带来新机遇。</p>",

            "<p>畜牧养殖技术提升，提高产量与质量，满足市场需求。</p><p>科学饲料配比和疾病防控体系是规模化养殖的关键。</p>",

            "<p>农业可持续发展是未来方向，保护土地资源，造福子孙后代。</p><p>推广免耕技术和生态种植，有助于实现长期稳产。</p>",

            "<p>农用无人机应用广泛，喷洒农药、监测作物，效率倍增。</p><p>相比传统方式，无人机作业更精准、安全、节省成本。</p>",

            "<p>农业大数据应用助力精准决策，提高农业整体管理水平。</p><p>通过对气象、土壤、产量等数据的分析，优化种植结构和管理流程。</p>"
    };

    public static List<WebTagDto> getTags(List<SkcTag> alltags, int i) {
        List<SkcTag> copy = new ArrayList<>(alltags); // 创建副本，避免修改原列表
        Collections.shuffle(copy); // 打乱顺序
        List<SkcTag> sub = copy.subList(0, i); // 取出前 count 个作为随机结果
        List<WebTagDto> dtos = sub.stream().map(node -> new WebTagDto("2", node.getName(), node.getTagkey())).toList();
        return dtos;
    }

    public static List<WebTypeDto> getTypes(List<SkcType> alltypes, int i) {
        List<SkcType> copy = new ArrayList<>(alltypes); // 创建副本，避免修改原列表
        Collections.shuffle(copy); // 打乱顺序
        List<SkcType> sub = copy.subList(0, i); // 取出前 count 个作为随机结果
        List<WebTypeDto> dtos = sub.stream().map(node -> {
            WebTypeDto type = new WebTypeDto();
            type.setId(node.getId());
            type.setName(node.getName());
            return type;
        }).toList();
        return dtos;
    }
}