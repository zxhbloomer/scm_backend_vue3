package com.xinyirun.scm.bean.system.vo.sys.config.dict;

import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 字典类型列表的返回结果。
 *
 * <p>detail 放分页行，sortName 与 sortDir 是本次实际生效的排序，页面据此画表头箭头。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class SDictTypeListResultVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 4417829036510293841L;

    /**
     * 分页后的字典类型数据
     */
    private IPage<SDictTypeVo> detail;

    /**
     * 本次实际生效的排序字段名。普通列是字段名，自定义列是列名
     */
    private String sortName;

    /**
     * 本次实际生效的排序方向，asc 或 desc
     */
    private String sortDir;
}
