package com.xinyirun.scm.core.system.mapper.sys.table;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 表格外观与分页配置查询。
 *
 * <p>只做读取：按页面与登录人取一条。写入一律走 BaseMapper 的 insert 与 updateById，
 * 这样数据变更能被统一记录，也能拿到更新前后的值。
 */
@Mapper
public interface STableStyleConfigMapper extends BaseMapper<STableStyleConfigEntity> {

    /**
     * 取当前登录人在某个页面上保存过的外观配置。
     *
     * <p>唯一键是 (page_code, staff_id)，正常只会有一条；加 LIMIT 1 是为了在极端情况下
     * 也稳定返回一行，不让调用方拿到多于一条的结果。
     *
     * @param pageCode - 页面标识，取自路由 meta.page_code
     * @param staffId - 当前登录员工的 staff_id
     * @returns 查不到时返回 null，调用方按没有配置处理
     */
    @Select("""
            SELECT t1.id, t1.page_code, t1.staff_id, t1.style_json, t1.preset_json, t1.u_time, t1.dbversion
            FROM s_table_style_config t1
            WHERE t1.page_code = #{pageCode,jdbcType=VARCHAR}
              AND t1.staff_id = #{staffId,jdbcType=BIGINT}
            LIMIT 1
            """)
    STableStyleConfigVo selectByPageCodeAndStaff(@Param("pageCode") String pageCode,
                                                 @Param("staffId") Long staffId);
}
