package com.xinyirun.scm.bean.system.vo.common.export;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 字典类型导出弹窗用的字段清单，主表与明细两组字段一次返回。
 *
 * 字段来源是页面列配置与明细表结构，页面只照着渲染，不再各自维护一份字段表；
 * 导出时的字段校验复用同一份清单，前后端认的是同一个集合。
 */
@Data
@NoArgsConstructor
public class ExportFieldVo implements Serializable {

    private static final long serialVersionUID = 9173628405193847261L;

    /**
     * 字典类型主表可选的字段，顺序与页面列配置一致，隐藏列也在其中
     */
    private List<ExportFieldItemVo> mainFields;

    /**
     * 字典键值明细可选的字段，按明细表里列的定义顺序
     */
    private List<ExportFieldItemVo> itemFields;
}
