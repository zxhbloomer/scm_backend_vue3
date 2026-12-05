package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableConfigSaveAllVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStylePresetVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.core.system.mapper.sys.pages.SPagesMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableStyleConfigMapper;
import com.xinyirun.scm.core.system.service.sys.table.ISTableColumnConfigService;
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

    /** 预设整包体积上限，256KB 足够放下三套系统预设加若干自定义预设 */
    private static final int MAX_PRESET_BYTES = 256 * 1024;

    /** 页面默认预设整包体积上限，只放三套默认取值，64KB 足够 */
    private static final int MAX_PAGE_DEFAULT_BYTES = 64 * 1024;

    /** 自定义预设数量上限，超了影响加载与选择体验 */
    private static final int MAX_CUSTOM_PRESETS = 6;

    /** 配置结构里固定带的版本号，方便以后加字段时区分新旧数据；与表里的 dbversion 是两回事 */
    private static final int SCHEMA_VERSION = 1;

    /** 新行首次写入时的 dbversion 初值，后续更新不清零也不自增 */
    private static final int INITIAL_DB_VERSION = 1;

    @Autowired
    private STableStyleConfigMapper sTableStyleConfigMapper;

    @Autowired
    private SPagesMapper sPagesMapper;

    @Autowired
    private ISTableColumnConfigService iSTableColumnConfigService;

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
        String normalizedJson = normalizeStyleJson(styleJson);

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

    /**
     * 取页面外观预设：纯读，不写库、不补缺、不查列。
     *
     * <p>页面默认（s_pages.table_setting_json）与个人库（s_table_style_config.preset_json）
     * 是两份数据，这里各读各的、原样返回，合并交给前端。个人库没建行时 preset_json 为 null，
     * 页面默认没初始化时 page_default_json 为 null，调用方按「没配置」处理。
     */
    @Override
    public STableStylePresetVo getPreset(STableStylePresetVo vo) {
        Long staffId = SecurityUtil.getStaff_id();
        if (staffId == null) {
            throw new BusinessException("当前登录信息缺失，请重新登录");
        }
        String pageCode = vo == null ? null : vo.getPage_code();
        if (StringUtils.isBlank(pageCode)) {
            throw new BusinessException("页面标识不能为空，请刷新页面后重试");
        }
        pageCode = pageCode.trim();
        if (pageCode.length() > MAX_PAGE_CODE_LENGTH) {
            throw new BusinessException("页面标识过长");
        }

        String pageDefault = readPageDefault(pageCode);
        STableStyleConfigVo existing = sTableStyleConfigMapper.selectByPageCodeAndStaff(pageCode, staffId);
        return new STableStylePresetVo().setPage_code(pageCode)
                .setPage_default_json(pageDefault)
                .setPreset_json(existing == null ? null : existing.getPreset_json())
                .setInitialized(pageDefault != null && StringUtils.isNotBlank(pageDefault))
                .setU_time(existing == null ? null : existing.getU_time());
    }

    /**
     * 读页面默认预设整包。列里是空白或 null 都按「没初始化」处理，返回 null。
     *
     * @param pageCode 页面编码
     * @return 页面默认预设的整包 json，没初始化时返回 null
     */
    private String readPageDefault(String pageCode) {
        String json = sPagesMapper.selectTableSettingJsonByCode(pageCode);
        return StringUtils.isBlank(json) ? null : json;
    }

    /**
     * 页面默认为空时写入一次，已经有值就只读回库里的值，不覆盖。
     *
     * <p>条件更新只命中「列是 null 或空串」的行，没命中说明别人已经先写过，
     * 这时回读库里的值返回。入参是空白时只读不写。
     *
     * @param pageCode 页面编码
     * @param json 要写入的整包 json；空白表示这次不动页面默认
     * @return 最终生效的页面默认整包，页面不存在或没初始化时返回 null
     */
    private String writePageDefaultOnce(String pageCode, String json) {
        if (StringUtils.isBlank(json)) {
            return readPageDefault(pageCode);
        }
        int updated = sPagesMapper.updateTableSettingJsonIfBlank(pageCode, json);
        if (updated == 0) {
            return readPageDefault(pageCode);
        }
        return json;
    }

    /**
     * 保存页面外观预设：校验预设正文与页面默认，都过了再写库。
     *
     * <p>页面默认只在库里为空时写一次，已有值不覆盖；预设正文解析、补版本号、校验系统预设
     * 没被改（列编排允许改）后整包写入个人库。两步顺序固定，数据不成立就不写。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public STableStylePresetVo savePreset(STableStylePresetVo vo) {
        Long staffId = SecurityUtil.getStaff_id();
        if (staffId == null) {
            throw new BusinessException("当前登录信息缺失，未保存");
        }
        if (vo == null || StringUtils.isBlank(vo.getPage_code())) {
            throw new BusinessException("页面标识不能为空，请刷新页面后重试");
        }
        String pageCode = vo.getPage_code().trim();
        if (pageCode.length() > MAX_PAGE_CODE_LENGTH) {
            throw new BusinessException("页面标识过长");
        }

        // 页面默认：入参非空才校验并首次写入，空白表示这次不动，只读现有值
        String pageDefaultFinal;
        if (StringUtils.isNotBlank(vo.getPage_default_json())) {
            pageDefaultFinal = writePageDefaultOnce(pageCode, normalizePageDefaultJson(vo.getPage_default_json()));
        } else {
            pageDefaultFinal = readPageDefault(pageCode);
        }

        String presetJson = normalizePresetJson(vo.getPreset_json());
        LocalDateTime uTime = persistPreset(pageCode, staffId, presetJson);
        return new STableStylePresetVo().setPage_code(pageCode)
                .setPage_default_json(pageDefaultFinal)
                .setPreset_json(presetJson)
                .setInitialized(StringUtils.isNotBlank(pageDefaultFinal))
                .setU_time(uTime);
    }


    /**
     * 一次保存外观、列、预设与页面默认：哪项传了写哪项，空项不动。
     *
     * <p>四个可写项都先解析校验，不合法时在任何一路写库之前失败；页面默认只在库里为空时
     * 写一次，个人库（预设正文）与外观共读一行、共写一行，只读一次只写一次，避免两次整行
     * 回写互相覆盖。列单独走列服务，不在这里手写。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public STableStyleConfigVo saveAll(STableConfigSaveAllVo vo) {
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

        // 先解析校验再写库：不合法时不会留下半条记录
        String normalizedPageDefault = StringUtils.isNotBlank(vo.getPage_default_json())
                ? normalizePageDefaultJson(vo.getPage_default_json()) : null;
        String presetJson = StringUtils.isNotBlank(vo.getPreset_json())
                ? normalizePresetJson(vo.getPreset_json()) : null;
        String normalizedStyleJson = StringUtils.isNotBlank(vo.getStyle_json())
                ? normalizeStyleJson(vo.getStyle_json()) : null;

        // 页面默认：非空才首次写入，已有值不覆盖；空白跳过不读不写
        if (normalizedPageDefault != null) {
            writePageDefaultOnce(pageCode, normalizedPageDefault);
        }

        // 个人库（预设正文）与外观共读一行，只读一次
        boolean needRowWrite = presetJson != null || normalizedStyleJson != null;
        STableStyleConfigEntity row = null;
        boolean createNew = false;
        LocalDateTime now = LocalDateTime.now();
        if (needRowWrite) {
            STableStyleConfigVo existing = sTableStyleConfigMapper.selectByPageCodeAndStaff(pageCode, staffId);
            row = existing == null || existing.getId() == null
                    ? null
                    : sTableStyleConfigMapper.selectById(existing.getId());
            if (row == null) {
                // 无行按首次保存的写法建骨架，style_json 表上非空先给初值，再按本次入参覆盖
                row = new STableStyleConfigEntity()
                        .setPage_code(pageCode).setStaff_id(staffId)
                        .setStyle_json("{\"schemaVersion\":1}")
                        .setC_time(now).setC_id(staffId).setU_time(now).setU_id(staffId)
                        .setDbversion(INITIAL_DB_VERSION);
                createNew = true;
            }
        }

        // 列：非空才写，空不动列
        if (vo.getColumns() != null && !vo.getColumns().isEmpty()) {
            iSTableColumnConfigService.saveListAndReturn(vo.getColumns());
        }

        // 个人库与外观最后一起落一行，只写一次
        if (needRowWrite) {
            if (presetJson != null) {
                row.setPreset_json(presetJson);
            }
            if (normalizedStyleJson != null) {
                row.setStyle_json(normalizedStyleJson);
            }
            row.setU_time(now).setU_id(staffId);
            if (createNew) {
                try {
                    sTableStyleConfigMapper.insert(row);
                } catch (DuplicateKeyException e) {
                    // 两个请求同时首次保存会都判断为"没有记录"，唯一键只放行一条；撞键的这条改成覆盖已落地那行
                    STableStyleConfigVo conflicted = sTableStyleConfigMapper.selectByPageCodeAndStaff(pageCode, staffId);
                    STableStyleConfigEntity conflictRow = conflicted == null || conflicted.getId() == null
                            ? null
                            : sTableStyleConfigMapper.selectById(conflicted.getId());
                    if (conflictRow == null) {
                        throw new BusinessException("表格外观配置保存失败，请稍后重试", e);
                    }
                    if (presetJson != null) {
                        conflictRow.setPreset_json(presetJson);
                    }
                    if (normalizedStyleJson != null) {
                        conflictRow.setStyle_json(normalizedStyleJson);
                    }
                    conflictRow.setU_time(now).setU_id(staffId);
                    sTableStyleConfigMapper.updateById(conflictRow);
                }
            } else {
                sTableStyleConfigMapper.updateById(row);
            }
        }

        return get(pageCode);
    }

    /**
     * 解析外观配置：格式不对或超过 16KB 直接拒绝，通过后补版本号再返回，供保存外观与一次保存共用。
     *
     * @param styleJson 外观配置正文，必须非空
     * @return 补好版本号的整包字符串
     */
    private String normalizeStyleJson(String styleJson) {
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
        return parsed.toJSONString();
    }

    /**
     * 解析预设文档：格式不对直接拒绝，然后补版本号、校验系统预设没被改（列编排允许改），
     * 返回要写入的字符串。
     *
     * <p>系统预设只允许通过 overrides 改列，名字、类型、排序、样式都由服务端定死；
     * 自定义预设走 custom 数组，上限 6 套，名称不重复。
     */
    private String normalizePresetJson(String presetJson) {
        JSONObject document;
        try {
            document = JSONObject.parseObject(presetJson);
        } catch (Exception e) {
            throw new BusinessException("预设方案格式不正确，请稍后重试");
        }
        if (document == null) {
            throw new BusinessException("预设方案格式不正确，请稍后重试");
        }
        if (presetJson.getBytes(StandardCharsets.UTF_8).length > MAX_PRESET_BYTES) {
            throw new BusinessException("预设方案过大，请减少列或预设数量后重试");
        }
        document.put("schemaVersion", SCHEMA_VERSION);

        try {
            // 系统预设的覆盖项：恰好三键，每键只允许 columns
            JSONObject overrides = document.getJSONObject("overrides");
            if (overrides == null || overrides.size() != 3) {
                throw new BusinessException("预设方案格式不正确，请稍后重试");
            }
            for (String code : new String[]{"modern", "erp", "dense"}) {
                JSONObject override = overrides.getJSONObject(code);
                if (override == null || override.size() != 1 || !override.containsKey("columns")) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
                JSONArray columns = override.getJSONArray("columns");
                if (columns == null) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
                validateColumns(columns);
            }

            // 自定义预设：上限 6 套，逐条校验，名称不重复
            JSONArray custom = document.getJSONArray("custom");
            if (custom == null) {
                custom = new JSONArray();
            }
            if (custom.size() > MAX_CUSTOM_PRESETS) {
                throw new BusinessException("自定义预设最多 6 套");
            }
            for (int i = 0; i < custom.size(); i++) {
                JSONObject item = custom.getJSONObject(i);
                if (item == null) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
                if (item.getIntValue("type") != 2) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
                String code = item.getString("code");
                if (StringUtils.isBlank(code) || "modern".equals(code) || "erp".equals(code) || "dense".equals(code)) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
                if (item.containsKey("isDefault")) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
                String name = item.getString("name");
                if (name == null || name.length() < 1 || name.length() > 16) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
                for (int j = 0; j < i; j++) {
                    if (name.equals(custom.getJSONObject(j).getString("name"))) {
                        throw new BusinessException("预设方案名称不能重复");
                    }
                }
                JSONArray columns = item.getJSONArray("columns");
                if (columns == null) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
                validateColumns(columns);
                if (!(item.get("style") instanceof JSONObject)) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
            }
            return document.toJSONString();
        } catch (JSONException e) {
            // 字段类型对不上时 fastjson 抛 JSONException，统一按格式不正确拒绝，避免 500
            throw new BusinessException("预设方案格式不正确，请稍后重试");
        }
    }

    /** 校验一套列编排：名字非空、固定值只允许 left/right/none/空、序号为非负整数、显示开关是布尔，序号列至多一条 */
    private void validateColumns(JSONArray columns) {
        int indexCount = 0;
        for (int i = 0; i < columns.size(); i++) {
            JSONObject column = columns.getJSONObject(i);
            if (column == null) {
                throw new BusinessException("预设方案格式不正确，请稍后重试");
            }
            String name = column.getString("name");
            if (StringUtils.isBlank(name)) {
                throw new BusinessException("预设方案格式不正确，请稍后重试");
            }
            if ("#".equals(name)) {
                indexCount++;
                if (indexCount > 1) {
                    throw new BusinessException("预设方案格式不正确，请稍后重试");
                }
            }
            String pin = column.getString("pin");
            if (pin == null || (!"left".equals(pin) && !"right".equals(pin) && !"none".equals(pin) && !"".equals(pin))) {
                throw new BusinessException("预设方案格式不正确，请稍后重试");
            }
            Integer order = column.getInteger("order");
            if (order == null || order < 0) {
                throw new BusinessException("预设方案格式不正确，请稍后重试");
            }
            if (!(column.get("show") instanceof Boolean)) {
                throw new BusinessException("预设方案格式不正确，请稍后重试");
            }
        }
    }

    /** 解析页面默认整包：格式不对直接拒绝；只校验结构与默认项唯一，不补版本号，返回要写入的字符串 */
    private String normalizePageDefaultJson(String json) {
        JSONObject document;
        try {
            document = JSONObject.parseObject(json);
        } catch (Exception e) {
            throw new BusinessException("页面默认预设格式不正确");
        }
        if (document == null) {
            throw new BusinessException("页面默认预设格式不正确");
        }
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_PAGE_DEFAULT_BYTES) {
            throw new BusinessException("页面默认预设过大");
        }
        try {
            JSONArray defaults = document.getJSONArray("defaults");
            if (defaults == null || defaults.size() != 3) {
                throw new BusinessException("页面默认预设格式不正确");
            }
            String[] codes = new String[]{"modern", "erp", "dense"};
            boolean[] seen = new boolean[3];
            int defaultCount = 0;
            for (int i = 0; i < defaults.size(); i++) {
                JSONObject item = defaults.getJSONObject(i);
                if (item == null) {
                    throw new BusinessException("页面默认预设格式不正确");
                }
                int idx = -1;
                for (int c = 0; c < codes.length; c++) {
                    if (codes[c].equals(item.getString("code"))) {
                        idx = c;
                        break;
                    }
                }
                if (idx < 0 || seen[idx]) {
                    throw new BusinessException("页面默认预设格式不正确");
                }
                seen[idx] = true;
                if (item.getIntValue("type") != 1) {
                    throw new BusinessException("页面默认预设格式不正确");
                }
                if (StringUtils.isBlank(item.getString("name"))) {
                    throw new BusinessException("页面默认预设格式不正确");
                }
                JSONObject style = item.getJSONObject("style");
                if (style == null) {
                    throw new BusinessException("页面默认预设格式不正确");
                }
                for (String key : new String[]{"header", "cell", "row", "border", "fixed", "glass", "pager"}) {
                    if (!style.containsKey(key)) {
                        throw new BusinessException("页面默认预设格式不正确");
                    }
                }
                if (Boolean.TRUE.equals(item.getBoolean("isDefault"))) {
                    defaultCount++;
                }
            }
            if (defaultCount != 1) {
                throw new BusinessException("页面默认预设格式不正确");
            }
            return document.toJSONString();
        } catch (JSONException e) {
            // 字段类型对不上时 fastjson 抛 JSONException，统一按格式不正确拒绝，避免 500
            throw new BusinessException("页面默认预设格式不正确");
        }
    }

    /** 最小写入：已有记录只改预设正文与更新时间，没有则按首次初始化的写法建行并补 style_json（表上该列非空）。返回本次更新时间 */
    private LocalDateTime persistPreset(String pageCode, Long staffId, String presetJson) {
        LocalDateTime now = LocalDateTime.now();
        STableStyleConfigVo existing = sTableStyleConfigMapper.selectByPageCodeAndStaff(pageCode, staffId);
        if (existing == null || existing.getId() == null) {
            STableStyleConfigEntity entity = new STableStyleConfigEntity()
                    .setPage_code(pageCode).setStaff_id(staffId)
                    .setStyle_json("{\"schemaVersion\":1}")
                    .setPreset_json(presetJson)
                    .setC_time(now).setC_id(staffId).setU_time(now).setU_id(staffId)
                    .setDbversion(INITIAL_DB_VERSION);
            try {
                sTableStyleConfigMapper.insert(entity);
            } catch (DuplicateKeyException e) {
                // 两个请求同时首次保存会都判断为"没有记录"，唯一键只放行一条；撞键的这条改成覆盖已落地那行
                STableStyleConfigVo conflicted = sTableStyleConfigMapper.selectByPageCodeAndStaff(pageCode, staffId);
                STableStyleConfigEntity row = conflicted == null || conflicted.getId() == null
                        ? null
                        : sTableStyleConfigMapper.selectById(conflicted.getId());
                if (row == null) {
                    throw new BusinessException("表格外观配置保存失败，请稍后重试", e);
                }
                row.setPreset_json(presetJson).setU_time(now).setU_id(staffId);
                sTableStyleConfigMapper.updateById(row);
            }
            return now;
        }
        STableStyleConfigEntity row = sTableStyleConfigMapper.selectById(existing.getId());
        row.setPreset_json(presetJson).setU_time(now).setU_id(staffId);
        sTableStyleConfigMapper.updateById(row);
        return now;
    }
}
