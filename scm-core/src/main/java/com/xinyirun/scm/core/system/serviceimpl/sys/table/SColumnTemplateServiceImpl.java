package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONObject;
import com.xinyirun.scm.bean.entity.sys.table.SColumnTemplateEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.SColumnTemplateVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.SColumnTemplateMapper;
import com.xinyirun.scm.core.system.service.sys.table.ISColumnTemplateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * 列模板库的读写实现。
 *
 * <p>模板保存的整份列定义放在 payload 里，列数由 payload 数出来，不信任入参；
 * 名称重名时自动加副本序号，所以同一页面下可以有多个同名模板并存。
 */
@Service
public class SColumnTemplateServiceImpl implements ISColumnTemplateService {

    /** 一套模板允许的列数上限，与前端编排的画布容量一致 */
    private static final int MAX_COLUMNS = 20;

    /** 模板名称长度上限，与建表脚本的 varchar(64) 对齐 */
    private static final int MAX_NAME_LENGTH = 64;

    /** 模板说明长度上限，与建表脚本的 varchar(255) 对齐 */
    private static final int MAX_REMARK_LENGTH = 255;

    /** payload 体积上限，1MB 足够放下 20 列的完整编排 */
    private static final int MAX_PAYLOAD_BYTES = 1024 * 1024;

    /** 示例行体积上限，超出的示例直接丢掉，不影响模板本身保存 */
    private static final int MAX_SAMPLE_BYTES = 8 * 1024;

    /** 重名时最多试到「原名 副本30」，再多让用户自己换名字 */
    private static final int MAX_COPY_INDEX = 30;

    private static final String COPY_SUFFIX = "副本";

    @Autowired
    private SColumnTemplateMapper sColumnTemplateMapper;

    @Override
    public List<SColumnTemplateVo> list(String pageCode) {
        String code = trim(pageCode);
        if (code.isEmpty()) {
            return Collections.emptyList();
        }
        return sColumnTemplateMapper.selectByPageCode(code, SecurityUtil.getStaff_id());
    }

    // 登录人当场取：缓存成字段会让生产路径漏赋值，写库时拿到 null
    /** 保存模板：id 为空是新增，有值是按 id 覆盖。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SColumnTemplateVo save(SColumnTemplateVo vo) {
        String pageCode = trim(vo.getPage_code());
        if (pageCode.isEmpty()) {
            throw new RuntimeException("页面标识不能为空，请刷新页面后重试");
        }

        String name = trim(vo.getTpl_name());
        if (name.isEmpty()) {
            throw new RuntimeException("模板名称不能为空");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new RuntimeException("模板名称最多 " + MAX_NAME_LENGTH + " 个字符");
        }
        if (vo.getRemark() != null && vo.getRemark().length() > MAX_REMARK_LENGTH) {
            throw new RuntimeException("模板说明最多 " + MAX_REMARK_LENGTH + " 个字符");
        }

        String payload = vo.getPayload();
        if (payload == null || payload.trim().isEmpty()) {
            throw new RuntimeException("模板内容不能为空");
        }
        if (payload.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            throw new RuntimeException("模板内容过大，请精简后再保存");
        }
        int columnCount = countColumns(payload);

        SColumnTemplateVo old = vo.getId() == null ? null : sColumnTemplateMapper.selectVoById(vo.getId());
        if (vo.getId() != null && old == null) {
            throw new RuntimeException("模板不存在或已删除");
        }

        Long currentStaffId = SecurityUtil.getStaff_id();
        Long currentUserId = SecurityUtil.getLoginUser_id();
        boolean overwrite = old != null;
        boolean systemTarget = overwrite && Integer.valueOf(1).equals(old.getIs_system());
        if (overwrite) {
            if (!pageCode.equals(old.getPage_code())) {
                throw new RuntimeException("模板不存在或已删除");
            }
            if (systemTarget) {
                // 系统模板全员共用，换掉编排影响所有人：只放行业务管理员，名称与归属仍不动
                if (!Boolean.TRUE.equals(SecurityUtil.getUserSession().getUser_info().getIs_biz_admin())) {
                    throw new RuntimeException("无权修改系统模板，请另存为我的模板");
                }
            } else if (!currentStaffId.equals(old.getStaff_id())) {
                throw new RuntimeException("只能操作自己的模板");
            }
            if (Boolean.TRUE.equals(vo.getSave_as_system())) {
                throw new RuntimeException("覆盖不能改归属，请另存为我的模板");
            }
        } else if (Boolean.TRUE.equals(vo.getSave_as_system())
                && !Boolean.TRUE.equals(SecurityUtil.getUserSession().getUser_info().getIs_biz_admin())) {
            throw new RuntimeException("无权保存为系统模板");
        }

        boolean asSystem = !overwrite && Boolean.TRUE.equals(vo.getSave_as_system());
        Long staffId = overwrite ? old.getStaff_id() : (asSystem ? 0L : currentStaffId);
        Integer isSystem = overwrite ? old.getIs_system() : (asSystem ? Integer.valueOf(1) : Integer.valueOf(0));
        // 系统模板只换内容，名称留给全员看到的那一个
        String finalName = systemTarget
                ? old.getTpl_name()
                : uniqueName(pageCode, staffId, isSystem, name, overwrite ? old.getId() : 0L);

        SColumnTemplateEntity entity = new SColumnTemplateEntity();
        entity.setId(overwrite ? old.getId() : null);
        entity.setPage_code(overwrite ? old.getPage_code() : pageCode);
        entity.setStaff_id(staffId);
        entity.setIs_system(isSystem);
        entity.setTpl_name(finalName);
        entity.setRemark(vo.getRemark() == null ? "" : vo.getRemark());
        entity.setColumn_count(columnCount);
        entity.setPayload(payload);
        entity.setSample_json(normalizeSample(vo.getSample_json()));

        LocalDateTime now = LocalDateTime.now();
        if (overwrite) {
            entity.setC_time(old.getC_time());
            entity.setC_id(old.getC_id());
        } else {
            entity.setC_time(now);
            entity.setC_id(currentUserId);
        }
        entity.setU_time(now);
        entity.setU_id(currentUserId);
        entity.setDbversion(null);

        if (overwrite) {
            sColumnTemplateMapper.updateById(entity);
        } else {
            sColumnTemplateMapper.insert(entity);
        }

        SColumnTemplateVo result = new SColumnTemplateVo();
        result.setId(entity.getId());
        result.setTpl_name(finalName);
        result.setIs_system(isSystem);
        result.setColumn_count(columnCount);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        if (id == null) {
            throw new RuntimeException("模板不存在或已删除");
        }
        SColumnTemplateVo old = sColumnTemplateMapper.selectVoById(id);
        if (old == null) {
            throw new RuntimeException("模板不存在或已删除");
        }
        if (Integer.valueOf(1).equals(old.getIs_system())) {
            // 系统模板全员共用，删掉影响所有人：只放行业务管理员
            if (!Boolean.TRUE.equals(SecurityUtil.getUserSession().getUser_info().getIs_biz_admin())) {
                throw new RuntimeException("无权删除系统模板");
            }
        } else if (!SecurityUtil.getStaff_id().equals(old.getStaff_id())) {
            throw new RuntimeException("只能操作自己的模板");
        }
        sColumnTemplateMapper.deleteById(id);
    }

    /** 数 payload 里的列数；不是合法 JSON 或没有 columns 数组按格式不支持处理。 */
    private int countColumns(String payload) {
        JSONArray columns;
        try {
            JSONObject root = JSON.parseObject(payload);
            columns = root == null ? null : root.getJSONArray("columns");
        } catch (JSONException e) {
            throw new RuntimeException("模板内容格式不支持，请刷新页面后重试");
        }
        if (columns == null) {
            throw new RuntimeException("模板内容格式不支持，请刷新页面后重试");
        }
        if (columns.isEmpty() || columns.size() > MAX_COLUMNS) {
            throw new RuntimeException("一套模板的列数要在 1 到 " + MAX_COLUMNS + " 之间");
        }
        return columns.size();
    }

    /** 取名：原名没占用就用原名，否则依次试「原名 副本」「原名 副本2」到最后兜不住为止。 */
    private String uniqueName(String pageCode, Long staffId, Integer isSystem, String name, Long excludeId) {
        if (sColumnTemplateMapper.countByName(pageCode, staffId, isSystem, name, excludeId) == 0) {
            return name;
        }
        for (int i = 1; i <= MAX_COPY_INDEX; i++) {
            // 原名可能已经顶到 64 字，拼上序号就超列宽：先把原名截短，给序号留位置
            String suffix = " " + COPY_SUFFIX + (i == 1 ? "" : String.valueOf(i));
            String base = name.length() + suffix.length() > MAX_NAME_LENGTH
                    ? name.substring(0, MAX_NAME_LENGTH - suffix.length())
                    : name;
            String candidate = base + suffix;
            if (sColumnTemplateMapper.countByName(pageCode, staffId, isSystem, candidate, excludeId) == 0) {
                return candidate;
            }
        }
        throw new RuntimeException("同名模板过多，请换个名称");
    }

    /** 示例行只服务于卡片预览：空、超大、不是 JSON 对象都丢掉，不因此拦住模板保存。 */
    private String normalizeSample(String sampleJson) {
        if (sampleJson == null || sampleJson.trim().isEmpty()) {
            return null;
        }
        if (sampleJson.getBytes(StandardCharsets.UTF_8).length > MAX_SAMPLE_BYTES) {
            return null;
        }
        try {
            return JSON.parseObject(sampleJson) == null ? null : sampleJson;
        } catch (JSONException e) {
            return null;
        }
    }

    /** null 安全去首尾空格。 */
    private String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
