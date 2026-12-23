package org.farm2.social.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.elementplus.Icons;
import org.farm2.social.domain.SocialComment;
import org.farm2.social.dto.SocialCommentDto;
import org.farm2.social.service.SocialCommentServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**评论表 
 * @author cbtg自动生成  2025-4-21 11:09:29 
 */
@RestController
@RequestMapping("/api/socialcomment")
public class SocialCommentController {
    @Autowired
    private SocialCommentServiceInter socialCommentServiceImpl;

    /**
     * 条件查询
     *
     * @param query 前端 DataQueryDto：除通用规则外，额外支持两个虚拟规则
     *              <ul>
     *              <li><b>COMMENTLEVEL</b> = all | top | reply —— 评论层级筛选；
     *                  top=仅一级评论（PARENTID='NONE'），reply=仅回复评论（PARENTID&lt;&gt;'NONE'），
     *                  all=不限（默认）。后端自行 addRule，**用完即 removeRule** 避免被当列名匹配。</li>
     *              <li><b>ONLYLEAF</b> = true | false —— 是否仅展示无回复的评论；
     *                  开启时强制只看一级评论中没有任何子回复的（回复评论一定被排除）。
     *                  后端走 <code>setRuleAsSql</code> 把同名 DBRule 整体替换为 SqlRule，
     *                  **不要预先 removeRule**，否则 setRuleAsSql 找不到规则不会注入 SQL 子句。</li>
     *              </ul>
     * @return
     */
    @PreAuthorize("@farmAction.has('socialComment.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (APPID like ? or NOTE like ?)", FarmDbLikeModel.ALL);
        // 解析评论层级（自管 addRule，预先 removeRule 避免被当列名匹配）
        String commentLevel = "all";
        Object levelObj = dataQuery.getRuleValue("COMMENTLEVEL");
        if (levelObj != null) {
            commentLevel = levelObj.toString();
        }
        dataQuery.removeRule("COMMENTLEVEL");
        // 解析仅无回复开关：保留 DBRule 给 setRuleAsSql 替换，**不要预先 removeRule**
        boolean onlyLeaf = false;
        Object onlyLeafObj = dataQuery.getRuleValue("ONLYLEAF");
        if (onlyLeafObj != null) {
            onlyLeaf = "true".equalsIgnoreCase(onlyLeafObj.toString());
        }
        if (onlyLeaf) {
            // 仅无回复的评论：一级评论（PARENTID='NONE'）且没有任何子回复
            dataQuery.addRule(new DBRule("PARENTID", "NONE", "="));
            // setRuleAsSql 找到 key=ONLYLEAF 的 DBRule 后整条替换为 SqlRule，NOT EXISTS 子查询才真正进 WHERE
            dataQuery.setRuleAsSql("ONLYLEAF",
                    "and NOT EXISTS (SELECT 1 FROM SOCIAL_COMMENT B WHERE B.PARENTID = A.ID)",
                    FarmDbLikeModel.ALL);
        } else {
            // 不开启时手动移除 ONLYLEAF，避免它被当成列名去查
            dataQuery.removeRule("ONLYLEAF");
            if ("top".equalsIgnoreCase(commentLevel)) {
                dataQuery.addRule(new DBRule("PARENTID", "NONE", "="));
            } else if ("reply".equalsIgnoreCase(commentLevel)) {
                dataQuery.addRule(new DBRule("PARENTID", "NONE", "<>"));
            }
        }
        DataResult result = socialCommentServiceImpl.searchSocialComment(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }
    
    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return 
    @PreAuthorize("@farmAction.has('socialComment.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
        if(!dataQuery.hasRules()){
            dataQuery.addRule(new DBRule("PARENTID","NONE","="));
        }
        DataResult result = socialCommentServiceImpl.searchSocialComment(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", socialCommentServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }    
    */
    
    
    /**[tree：树形结构使用]
     * 查询树
     *
     * @param query
     * @return
     
    @PreAuthorize("@farmAction.has('socialComment.query')")
    @PostMapping("/tree")
    public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setPageSizeAll();
        dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
        Object parentid = dataQuery.getRuleValue("PARENTID");
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("ICON", Icons.HomeFilled.getSvg());
            node.put("NAME", "评论表");
            node.put("isLeaf", socialCommentServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
            list.add(node);
            DataResult result = new DataResult(list, 1);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
         DataResult result = socialCommentServiceImpl.searchSocialComment(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", socialCommentServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
                row.put("value", row.get("ID"));
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }
    */
    
    
        /**[tree：树形结构使用]
     * 移动节点结构
     *
     * @param paras
     * @return
  
    @PreAuthorize("@farmAction.has('socialComment.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        socialCommentServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }
       */

      /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return
     
    @PreAuthorize("@farmAction.has('socialComment.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autosort(@RequestBody List<String> ids) {
        socialCommentServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }*/



    /**
     * 添加数据
     *
     * @param socialCommentDto
     * @return
     */
    @PreAuthorize("@farmAction.has('socialComment.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody SocialCommentDto socialCommentDto) {
        SocialComment socialComment = socialCommentServiceImpl.insertSocialCommentEntity(FarmBeanUtils.copyProperties(socialCommentDto, new SocialComment()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, socialComment.getId());
    }

    /**修改数据
     * @param id
     * @param socialCommentDto
     * @return
     */
    @PreAuthorize("@farmAction.has('socialComment.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SocialCommentDto socialCommentDto) {
        socialCommentDto.setId(id);
        socialCommentServiceImpl.editSocialCommentEntity(FarmBeanUtils.copyProperties(socialCommentDto, new SocialComment()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**删除数据
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('socialComment.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        socialCommentServiceImpl.delSocialComment(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('socialComment.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            socialCommentServiceImpl.delSocialComment(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**数据浏览
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('socialComment.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SocialComment socialComment = socialCommentServiceImpl.getSocialCommentById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(socialComment, new SocialCommentDto()));
    }
}
