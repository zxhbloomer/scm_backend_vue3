package com.xinyirun.scm.core.system.mapper.sys.columns;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinyirun.scm.bean.entity.sys.columns.SColumnSizeEntity;
import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeVo;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * <p>
 * 表格列宽 Mapper 接口
 * </p>
 *
 * <p>只保留查询。写入与删除走 BaseMapper 上的实体方法（delete、saveBatch），
 * 由数据变更拦截器按实体比对变更前的行；手写 SQL 拿不到变更前的数据。
 * </p>
 *
 * @author zxh
 * @since 2020-06-09
 */
@Repository
public interface SColumnSizeMapper extends BaseMapper<SColumnSizeEntity> {

    /**
     * 按页面与员工取已保存的列宽。
     *
     * <p>只取 type 为空的行：这一页的宽度只保存一份，不再按表格类型分版本。
     */
    @Select("""
        SELECT
            t1.page_code,
            t1.column_property,
            t1.column_label,
            t1.column_index,
            t1.min_width,
            t1.real_width,
            t1.staff_id,
            t1.type
        FROM
            s_column_size AS t1
        WHERE t1.page_code = #{p1.page_code}
            AND t1.staff_id = #{p1.staff_id}
            AND t1.type IS NULL
        """)
    List<SColumnSizeVo> getColumnSizeByPageAndStaff(@Param("p1") SColumnSizeVo searchCondition);
}
