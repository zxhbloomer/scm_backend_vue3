package com.xinyirun.scm.bean.system.vo.sys.table;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 列编排配置的出入参。
 *
 * <p>能从库里的编排 JSON 解析出结构时只带 panel；解析不了时 panel 为空，
 * 同时给出原始文本和原因，前端照常显示列名并拒绝进入设计器。
 * dbversion 随读出的编排一起返回，前端保存时原样带回，服务端用它做条件更新，
 * 期间被他人改过就报冲突；id 只在服务端差异更新时使用，不出现在接口返回里。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = false)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class STableColumnRenderVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 7712938456120938475L;

    /**
     * 编排行主键，只在服务端差异更新时使用
     */
    private Long id;

    /**
     * 列名，与列配置的 name 一致
     */
    private String column_name;

    /**
     * 编排结构，字段由前端设计器约定
     */
    private Object panel;

    /**
     * 解析失败时的原始 JSON 文本
     */
    private String rawPanel;

    /**
     * 解析失败原因，供页面提示
     */
    private String readError;

    /**
     * 数据版本，读出时随编排一起返回，保存时原样带回；服务端按它做条件更新，不匹配即判定配置已被他人修改
     */
    private Integer dbversion;
}
