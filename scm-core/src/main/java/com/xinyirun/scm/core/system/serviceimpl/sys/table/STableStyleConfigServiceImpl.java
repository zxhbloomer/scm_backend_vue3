package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.core.system.mapper.sys.table.STableStyleConfigMapper;
import com.xinyirun.scm.core.system.service.sys.table.ISTableStyleConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

/**
 * 表格外观与分页配置的读写实现。
 *
 * <p>外观配置是「页面 × 登录人」的一整套，按唯一键 (page_code, staff_id) 判断新增还是覆盖：
 * 查到已有记录就更新，没有就插入，不信任前端传来的主键。归属人一律取当前登录人，
 * 前端即使传了 staff_id 也不采信，避免改到别人的配色。
 *
 * <p>登录人必须当场取，不缓存成字段：生产路径里这个值来自会话，服务实例被复用时
 * 缓存的旧值会带出别人的数据。
 */
@Service
public class STableStyleConfigServiceImpl extends ServiceImpl<STableStyleConfigMapper, STableStyleConfigEntity>
        implements ISTableStyleConfigService {

    /** 页面标识长度上限，与建表脚本的 varchar(64) 对齐 */
    private static final int MAX_PAGE_CODE_LENGTH = 64;

    /** 外观配置体积上限，16KB 足够放下 16 项自定义颜色与档位 */
    private static final int MAX_STYLE_BYTES = 16 * 1024;

    /** 配置结构里固定带的版本号，方便以后加字段时区分新旧数据；与表里的 dbversion 是两回事 */
    private static final int SCHEMA_VERSION = 1;

    /** 新行落库时的 dbversion 初值，后续更新不清零也不自增 */
    private static final int INITIAL_DB_VERSION = 1;

    @Autowired
    private STableStyleConfigMapper sTableStyleConfigMapper;

    /**
     * 取当前登录人在指定页面上的外观配置。
     *
     * <p>取不到登录人或页面标识为空时直接返回 null，不查库：这两种情况都注定查不到记录，
     * 让调用方统一按「没有配置」处理，不必每个页面各自判空。
     */
    @Override
    public STableStyleConfigVo get(String pageCode) {
        // 登录信息当场取：缓存成字段时，非页面线程调用会拿到 null
        Long staffId = SecurityUtil.getStaff_id();
        if (staffId == null || StringUtils.isBlank(pageCode)) {
            return null;
        }
        return sTableStyleConfigMapper.selectByPageCodeAndStaff(pageCode.trim(), staffId);
    }

    /**
     * 保存外观配置：已有记录覆盖，没有则新增。
     *
     * <p>校验顺序是先看登录人与页面标识，再看配置正文，最后才写库，这样数据不成立的请求
     * 不会留下半条记录。配置正文按 JSON 解析一次：解析不过直接拒绝，解析通过后补上
     * schemaVersion 再存，保证入库的每一份配置都带版本号。
     *
     * @param vo - 至少带 page_code 与 style_json
     * @returns 写入后重新读出的配置，包含主键与更新时间
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public STableStyleConfigVo save(STableStyleConfigVo vo) {
        Long staffId = SecurityUtil.getStaff_id();
        if (staffId == null) {
            throw new BusinessException("当前登录信息缺失，未保存");
        }

        String pageCode = vo == null ? null : vo.getPage_code();
        if (StringUtils.isBlank(pageCode)) {
            throw new BusinessException("页面标识不能为空，请刷新页面后重试");
        }
        pageCode = pageCode.trim();
        if (pageCode.length() > MAX_PAGE_CODE_LENGTH) {
            throw new BusinessException("页面标识过长");
        }

        String styleJson = vo.getStyle_json();
        if (StringUtils.isBlank(styleJson)) {
            throw new BusinessException("表格外观配置不能为空");
        }
        if (styleJson.getBytes(StandardCharsets.UTF_8).length > MAX_STYLE_BYTES) {
            throw new BusinessException("表格外观配置过大，请减少自定义颜色数量后重试");
        }

        JSONObject parsed;
        try {
            parsed = JSON.parseObject(styleJson);
        } catch (Exception e) {
            throw new BusinessException("表格外观配置格式不正确");
        }
        if (parsed == null) {
            throw new BusinessException("表格外观配置格式不正确");
        }
        // 版本号由服务端写死，避免前端传旧值
        parsed.put("schemaVersion", SCHEMA_VERSION);
        String normalizedJson = parsed.toJSONString();

        STableStyleConfigVo existing = sTableStyleConfigMapper.selectByPageCodeAndStaff(pageCode, staffId);
        // 项目全局配置 update-strategy=ALWAYS，updateById 会把实体里每个字段都写进 SQL，
        // 只带要改的字段会把页面标识、归属人、创建信息刷成空；所以先取回整行再覆盖要改的项
        STableStyleConfigEntity old = existing == null || existing.getId() == null
                ? null
                : sTableStyleConfigMapper.selectById(existing.getId());
        LocalDateTime now = LocalDateTime.now();
        if (old == null) {
            STableStyleConfigEntity entity = new STableStyleConfigEntity()
                    .setPage_code(pageCode)
                    .setStaff_id(staffId)
                    .setStyle_json(normalizedJson)
                    .setC_time(now)
                    .setC_id(staffId)
                    .setU_time(now)
                    .setU_id(staffId)
                    .setDbversion(INITIAL_DB_VERSION);
            try {
                sTableStyleConfigMapper.insert(entity);
                return get(pageCode);
            } catch (DuplicateKeyException e) {
                // 两个请求同时首次保存会都判断为"没有记录"，唯一键只放行一条。
                // 撞键的这条改成覆盖已落地的那行，用户看到的是保存成功，而不是 500。
                STableStyleConfigVo conflicted = sTableStyleConfigMapper.selectByPageCodeAndStaff(pageCode, staffId);
                STableStyleConfigEntity row = conflicted == null || conflicted.getId() == null
                        ? null
                        : sTableStyleConfigMapper.selectById(conflicted.getId());
                if (row == null) {
                    throw new BusinessException("表格外观配置保存失败，请稍后重试", e);
                }
                row.setStyle_json(normalizedJson).setU_time(now).setU_id(staffId);
                sTableStyleConfigMapper.updateById(row);
                return get(pageCode);
            }
        }

        old.setStyle_json(normalizedJson).setU_time(now).setU_id(staffId);
        sTableStyleConfigMapper.updateById(old);
        return get(pageCode);
    }
}
