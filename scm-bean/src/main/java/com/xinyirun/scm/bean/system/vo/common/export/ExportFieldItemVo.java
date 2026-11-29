package com.xinyirun.scm.bean.system.vo.common.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 导出弹窗里的一个可选字段。
 *
 * 主表与明细共用这个结构：key 与 label 两组都有；
 * 排序、隐藏、能否取到值只有主表那组使用，明细没有这三项，为空时不出现在接口出参里。
 */
@Data
@NoArgsConstructor
public class ExportFieldItemVo implements Serializable {

    private static final long serialVersionUID = 6048172930418265013L;

    /**
     * 提交给导出接口的字段名：主表取列配置的 name 列，明细取明细表的字段名
     */
    private String key;

    /**
     * 表头文字：主表取列配置的 label，明细取列注释，导出时写进 Excel 首行
     */
    private String label;

    /**
     * 列配置里的排序值，值越小越靠前；明细按表里列的定义顺序给出，不带这一项
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer sort;

    /**
     * 该列在页面「自定义列」里被停用（is_enable = 0）：页面画删除线，导出时不包含
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean hidden;

    /**
     * 后端能否按这个字段名取到值，取不到的列页面置灰不可勾选；
     * 明细字段全部来自明细表自身的列，都能取到，不带这一项
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean exportable;

    public ExportFieldItemVo(String key, String label) {
        this.key = key;
        this.label = label;
    }
}
