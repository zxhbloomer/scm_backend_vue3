package com.xinyirun.scm.bean.system.vo.sys.table;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 新增自定义列时，前端临时键与服务端最终列名的对应关系。
 *
 * <p>列名由服务端生成，前端保存后要用这份对应关系把草稿里的 client_key 换成真实列名。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class STableColumnCreatedMappingVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 3318927465192837465L;

    /**
     * 前端提交时给的临时键
     */
    private String client_key;

    /**
     * 服务端生成的列名
     */
    private String name;

    /**
     * 所属分组父列的列名，顶级列为空
     */
    private String parent_name;
}
