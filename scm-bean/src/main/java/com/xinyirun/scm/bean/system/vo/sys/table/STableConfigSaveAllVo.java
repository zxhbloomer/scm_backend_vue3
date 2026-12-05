package com.xinyirun.scm.bean.system.vo.sys.table;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.util.List;

/**
 * 一次保存外观、列、预设与页面默认。
 * 五项全可空，空表示这次不动它；不允许把 null 当空串写库。
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
public class STableConfigSaveAllVo implements Serializable {

    private static final long serialVersionUID = 202612040002L;

    @NotBlank(message = "页面标识不能为空，请刷新页面后重试")
    @Size(max = 64, message = "页面标识过长")
    private String page_code;

    private String style_json;

    private List<STableColumnConfigVo> columns;

    private String preset_json;

    /** 页面默认预设的整包 JSON；空表示这次不改页面默认 */
    private String page_default_json;
}
