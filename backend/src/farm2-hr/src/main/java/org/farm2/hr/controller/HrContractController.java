package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrContract;
import org.farm2.hr.dto.HrContractDto;
import org.farm2.hr.service.HrContractServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 劳动合同台账
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hrcontract")
public class HrContractController {
    @Autowired
    private HrContractServiceInter hrContractServiceImpl;

    /**
     * 台账查询（join 用户/机构，物理分页；EXPIRE_STATUS 六档互斥；默认 CTEND 升序临期在前）
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('hrEmpContract.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setRuleAsSql("default", HrContractServiceInter.KEYWORD_FILTER_SQL, FarmDbLikeModel.ALL);
        DataResult result = hrContractServiceImpl.searchContract(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 员工自助：本人合同查询（登录即可）。
     * 入参规则整体忽略——服务端从登录上下文硬取登录名强制本人过滤，
     * 防无 hrEmpContract.query 权限的用户借本端点越权拉他人合同；返回行与 /query 同构。
     */
    @PreAuthorize("@farmAction.has('SYS.login')")
    @PostMapping("/mine/query")
    public FarmResponseResult mineQuery(@RequestBody DataQueryDto query) {
        FarmUserContext current = FarmUserContextLoader.getCurrentUser();
        DataResult result = hrContractServiceImpl.searchMyContracts(
                current.getLoginname(), DataQuery.getInstance(query));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 登记合同（含续签）
     *
     * @param dto
     * @return
     */
    @PreAuthorize("@farmAction.has('hrEmpContract.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody HrContractDto dto) {
        HrContract contract = hrContractServiceImpl.insertContractEntity(
                FarmBeanUtils.copyProperties(dto, new HrContract()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, contract.getId());
    }

    /**
     * 修改合同（解除/撤销自动联动提醒队列）
     *
     * @param id
     * @param dto
     * @return
     */
    @PreAuthorize("@farmAction.has('hrEmpContract.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody HrContractDto dto) {
        dto.setId(id);
        hrContractServiceImpl.editContractEntity(FarmBeanUtils.copyProperties(dto, new HrContract()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除合同（软删 + 待发提醒取消 + 附件归属注销）
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('hrEmpContract.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        hrContractServiceImpl.delContract(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除合同
     *
     * @param ids 要删除的合同ID列表
     * @return
     */
    @PreAuthorize("@farmAction.has('hrEmpContract.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            hrContractServiceImpl.delContract(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 合同详情（行编辑回显）
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('hrEmpContract.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrContract contract = hrContractServiceImpl.getContractById(id);
        FarmExceptionUtils.throwNullEx(contract, I18n.msg("合同不存在:?", id));
        HrContractDto dto = FarmBeanUtils.copyProperties(contract, new HrContractDto());
        dto.setFiles(hrContractServiceImpl.resolveRowFiles(id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, dto);
    }
}
