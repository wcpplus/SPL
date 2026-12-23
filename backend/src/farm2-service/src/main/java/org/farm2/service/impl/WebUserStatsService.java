package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.skc.dao.SkcKnowDao;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.wdap.convertor.filemode.impl.ImgsFileMode;
import org.farm2.wdap.domain.WdapExtendFile;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.farm2.wdap.utils.FileModelUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 处理前台图标icon
 */
@Component
@Slf4j
public class WebUserStatsService {
    @Autowired
    private SkcKnowDao skcKnowDao;

    public Map<String, Integer> getUsersKnowCount(Set<String> loginnames, String startTime, String endTime) {
        if (StringUtils.isBlank(startTime)) {
            startTime = null;
        }
        if (StringUtils.isBlank(endTime)) {
            endTime = null;
        }
        //知识数量
        return skcKnowDao.getUsersKnowCount(loginnames, startTime, endTime);
    }

    public Map<String, Integer> getUsersQuestionCount(Set<String> loginnames, String startTime, String endTime) {
        //问题数量（问答模块已移除，返回空统计）
        return Map.of();
    }

    public Map<String, Integer> getUsersAnswerCount(Set<String> loginnames, String startTime, String endTime) {
        //回答数量（问答模块已移除，返回空统计）
        return Map.of();
    }

    public Map<String, Integer> getUsersCompleteCourseCount(Set<String> loginnames, String startTime, String endTime) {
        //用户完成课程数量（学习模块已移除，返回空统计）
        return Map.of();
    }

    public Map<String, Integer> getUsersCardCount(Set<String> loginnames, String startTime, String endTime) {
        //用户答卷数量（考试模块已移除，返回空统计）
        return Map.of();
    }

    public Map<String, Integer> getUsersCreatCourseCount(Set<String> loginnames, String startTime, String endTime) {
        //用户创建课程数量（学习模块已移除，返回空统计）
        return Map.of();
    }

    public Map<String, Integer> getUsersCreatPaperCount(Set<String> loginnames, String startTime, String endTime) {
        //用户创建答卷数量（考试模块已移除，返回空统计）
        return Map.of();
    }
}
