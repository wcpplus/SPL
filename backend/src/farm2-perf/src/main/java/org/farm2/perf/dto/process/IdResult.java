package org.farm2.perf.dto.process;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 新建过程数据返回的主键包装（F4）。
 *
 * <p>独立小对象而非裸 String：FarmResponseResult 的 String 重载会把字符串吞进 msg 致 data=null
 * （同 etask EtagResult 的应对范式）。
 *
 * @author farm2-perf
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class IdResult {

    /** 新建记录的 32 位主键 */
    private String id;
}
