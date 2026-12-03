package com.xinyirun.scm.core.system.mapper.sys.table;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinyirun.scm.bean.entity.sys.table.SColumnTemplateEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.SColumnTemplateVo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 列模板库查询。
 *
 * <p>只做读取：可见范围、按主键取单条、同名计数。写入一律走 BaseMapper 的 insert／updateById／deleteById，
 * 这样数据变更才能被统一记录，也能拿到更新前后的值。
 */
@Mapper
public interface SColumnTemplateMapper extends BaseMapper<SColumnTemplateEntity> {

    /**
     * 取某页面下当前人可见的模板：系统模板所有人可见，我的模板只有本人可见。
     *
     * <p>系统模板排在前面，同类内按更新时间倒序，最新改过的先出现。
     *
     * @param pageCode - 页面标识，按它隔离各页面的模板
     * @param staffId - 当前登录员工的 staff_id，用于筛出本人的模板
     * @returns 模板列表；没有可见模板时返回空列表。创建人不出参，故不查 c_id。
     */
    @Select("""
            SELECT id, page_code, staff_id, is_system, tpl_name, remark,
                   column_count, payload, sample_json, c_time, u_time
            FROM s_column_template
            WHERE page_code = #{pageCode}
              AND (
                    is_system = 1
                    OR (is_system = 0 AND staff_id = #{staffId})
                  )
            ORDER BY is_system DESC, u_time DESC
            """)
    List<SColumnTemplateVo> selectByPageCode(@Param("pageCode") String pageCode,
                                             @Param("staffId") Long staffId);

    /**
     * 按主键取一条模板，供覆盖保存与删除前判断归属用。
     *
     * <p>必须带出 c_id：覆盖保存要沿用原来的创建人，否则会被写空。
     *
     * @param id - 模板主键
     * @returns 查不到时返回 null。
     */
    @Select("""
            SELECT id, page_code, staff_id, is_system, tpl_name, remark,
                   column_count, payload, sample_json, c_time, c_id, u_time
            FROM s_column_template
            WHERE id = #{id}
            """)
    SColumnTemplateVo selectVoById(@Param("id") Long id);

    /**
     * 数一数同一归属下有多少条同名模板，用于重名时自动加副本序号。
     *
     * @param pageCode - 页面标识
     * @param staffId - 归属人；系统模板传 0
     * @param isSystem - 0 我的模板，1 系统模板
     * @param name - 待查的模板名称
     * @param excludeId - 要排除的模板主键，覆盖时传自己，新增传 0
     * @returns 同名条数；覆盖且名字没改时返回 0。
     */
    @Select("""
            SELECT COUNT(*)
            FROM s_column_template
            WHERE page_code = #{pageCode}
              AND staff_id = #{staffId}
              AND is_system = #{isSystem}
              AND tpl_name = #{name}
              AND id != #{excludeId}
            """)
    int countByName(@Param("pageCode") String pageCode,
                    @Param("staffId") Long staffId,
                    @Param("isSystem") Integer isSystem,
                    @Param("name") String name,
                    @Param("excludeId") Long excludeId);
}
