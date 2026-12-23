package org.farm2.social.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.elementplus.Icons;
import org.farm2.social.domain.EmsgUser;
import org.farm2.social.dto.EmsgUserDto;
import org.farm2.social.dto.ReceiverTypeDto;
import org.farm2.social.enums.SkcEmsgReceiverTypeEnum;
import org.farm2.social.service.EmsgUserServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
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

/**
 * 事件消息接收人
 *
 * @author cbtg自动生成  2026-5-12 21:37:28
 */
@RestController
@RequestMapping("/api/emsguser")
public class EmsgUserController {
    @Autowired
    private EmsgUserServiceInter emsgUserServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('emsgUser.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = emsgUserServiceImpl.searchEmsgUser(dataQuery);
        result.runDataHandle(node -> {
            SkcEmsgReceiverTypeEnum type = SkcEmsgReceiverTypeEnum.getByCode((String) node.get("RECEIVERTYPE"));
            node.put("TYPEALT", type == null ? node.get("RECEIVERTYPE") : type.getNote());
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    @PreAuthorize("@farmAction.has('emsgUser.query')")
    @PostMapping("/receiverTypes")
    public FarmResponseResult receiverTypes(@RequestBody DataQueryDto query) {
        List<ReceiverTypeDto> flags = new ArrayList<>();
        //接收人类型清单
        for (SkcEmsgReceiverTypeEnum flagEnum : SkcEmsgReceiverTypeEnum.values()) {
            ReceiverTypeDto dto = new ReceiverTypeDto();
            dto.setKey(flagEnum.name());
            dto.setNote(flagEnum.getNote());
            flags.add(dto);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, flags);
    }
    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return
     @PreAuthorize("@farmAction.has('emsgUser.query')")
     @PostMapping("/query") public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
     if(!dataQuery.hasRules()){
     dataQuery.addRule(new DBRule("PARENTID","NONE","="));
     }
     DataResult result = emsgUserServiceImpl.searchEmsgUser(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", emsgUserServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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

     @PreAuthorize("@farmAction.has('emsgUser.query')")
     @PostMapping("/tree") public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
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
     node.put("NAME", "事件消息接收人");
     node.put("isLeaf", emsgUserServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
     list.add(node);
     DataResult result = new DataResult(list, 1);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     DataResult result = emsgUserServiceImpl.searchEmsgUser(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", emsgUserServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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

     @PreAuthorize("@farmAction.has('emsgUser.move')")
     @PostMapping("/move") public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
     emsgUserServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }
     */

    /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return

     @PreAuthorize("@farmAction.has('emsgUser.autosort')")
     @PostMapping("/autosort") public FarmResponseResult autosort(@RequestBody List<String> ids) {
     emsgUserServiceImpl.autoSort(ids);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }*/


    /**
     * 添加数据
     *
     * @param emsgUserDto
     * @return
     */
    @PreAuthorize("@farmAction.has('emsgUser.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody EmsgUserDto emsgUserDto) {
        EmsgUser emsgUser = emsgUserServiceImpl.insertEmsgUserEntity(FarmBeanUtils.copyProperties(emsgUserDto, new EmsgUser()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, emsgUser.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param emsgUserDto
     * @return
     */
    @PreAuthorize("@farmAction.has('emsgUser.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody EmsgUserDto emsgUserDto) {
        emsgUserDto.setId(id);
        emsgUserServiceImpl.editEmsgUserEntity(FarmBeanUtils.copyProperties(emsgUserDto, new EmsgUser()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('emsgUser.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        emsgUserServiceImpl.delEmsgUser(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('emsgUser.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            emsgUserServiceImpl.delEmsgUser(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('emsgUser.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        EmsgUser emsgUser = emsgUserServiceImpl.getEmsgUserById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(emsgUser, new EmsgUserDto()));
    }
}
