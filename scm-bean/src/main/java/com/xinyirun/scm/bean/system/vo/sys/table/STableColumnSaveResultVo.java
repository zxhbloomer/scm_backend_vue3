package com.xinyirun.scm.bean.system.vo.sys.table;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 保存列配置的返回结果。
 *
 * <p>一次保存会把列行整份重建，前端不能靠旧主键推断新列，因此这里直接给出保存后的完整列与新增列的列名映射。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class STableColumnSaveResultVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 8829103746510293847L;

    /**
     * 保存后的完整列配置，含分组子列
     */
    private List<STableColumnConfigVo> columns;

    /**
     * 新增列的临时键与最终列名
     */
    private List<STableColumnCreatedMappingVo> createdMappings;
}
