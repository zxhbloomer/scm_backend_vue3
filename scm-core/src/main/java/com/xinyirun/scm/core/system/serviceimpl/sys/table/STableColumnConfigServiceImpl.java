package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.xinyirun.scm.bean.entity.sys.table.STableColumnConfigEntity;
import com.xinyirun.scm.bean.entity.sys.table.STableColumnConfigDetailEntity;
import com.xinyirun.scm.bean.entity.sys.table.STableConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.pages.SPagesVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnCheckVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigDetailVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnCreatedMappingVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnRenderVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnSaveResultVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.common.utils.formula.FormulaEvaluator;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigDetailMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableConfigMapper;
import com.xinyirun.scm.core.system.mapper.sys.pages.SPagesMapper;
import com.xinyirun.scm.core.system.service.sys.table.ISTableColumnConfigService;
import com.xinyirun.scm.core.system.service.sys.table.ISTableColumnRenderService;
import com.xinyirun.scm.core.system.serviceimpl.common.autocode.STableAutoCodeServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author xinyirun
 * @since 2022-08-29
 */
@Service
public class STableColumnConfigServiceImpl extends ServiceImpl<STableColumnConfigMapper, STableColumnConfigEntity> implements ISTableColumnConfigService {

    /**
     * 用户自定义列的列性质值，内容由编排决定，导出与整表配置一起跳过
     */
    private static final String COLUMN_TYPE_CUSTOM = "2";

    /**
     * 自定义列列名前缀：叶列与分组父列分开，便于按前缀识别列的身份
     */
    private static final String NAME_PREFIX_LEAF = "custom_";
    private static final String NAME_PREFIX_GROUP = "group_";

    /**
     * 单列编排序列化后的字节上限，超过就说明设计得太大，写入前拒绝
     */
    private static final int PANEL_MAX_BYTES = 65536;

    /**
     * 单条公式的字符上限，与前端编辑期的限制保持一致
     */
    private static final int FORMULA_MAX_LENGTH = 1200;

    /**
     * 列名称的字符上限，与列配置表 label 字段长度一致
     */
    private static final int LABEL_MAX_LENGTH = 50;

    /**
     * 系统默认列数据归属的员工ID。它不是真实员工，只在个人列配置为空或恢复默认时读取。
     */
    private static final Long SYSTEM_DEFAULT_STAFF_ID = 0L;

    /**
    /**
     * 颜色只接受 6 位小写十六进制：前端保存前已把 #rgb 与四色中文名归一成 #rrggbb，后端不再兼容 3 位与 8 位
     */
    private static final Pattern COLOR_PATTERN = Pattern.compile("^#[0-9a-f]{6}$");

    /**
     * 样式里按颜色校验的键
     */
    private static final Set<String> STYLE_COLOR_KEYS = new HashSet<>(
            List.of("color", "bg", "border", "iconColor", "dotColor", "textBg"));

    /**
     * 边框线型只有实线、虚线、点线三种，与界面三档一一对应
     */
    private static final Set<String> BORDER_STYLES = new HashSet<>(List.of("solid", "dashed", "dotted"));

    /**
     * 边框四边开关的键名：取值只能是布尔，缺省或 null 都表示按画处理
     */
    private static final Set<String> BORDER_SIDE_KEYS = new HashSet<>(
            List.of("borderTop", "borderRight", "borderBottom", "borderLeft"));

    /**
     * 单元格内容来源：模板列概念已取消，只剩字段、计算列、固定文字
     */
    private static final Set<String> PANEL_KINDS = new HashSet<>(List.of("field", "calc", "fixed"));

    /**
     * 单元格数值格式
     */
    private static final Set<String> PANEL_FORMATS = new HashSet<>(List.of("text", "number", "money"));

    /**
     * 单元格渲染控件
     */
    private static final Set<String> CONTROL_KINDS = new HashSet<>(
            List.of("text", "tag", "progress", "avatar", "link", "image"));

    /**
     * 内容溢出方式
     */
    private static final Set<String> WRAP_MODES = new HashSet<>(List.of("clip", "wrap", "preserve"));

    /**
     * 条件里可用的比较方式，与前端保持同一份 10 个
     */
    private static final Set<String> CONDITION_OPS = new HashSet<>(
            List.of("eq", "neq", "gt", "gte", "lt", "lte", "contains", "notcontains", "empty", "notempty"));

    /**
     * 条件两侧取值的来源
     */
    private static final Set<String> CONDITION_SOURCES = new HashSet<>(List.of("field", "calc", "fixed"));

    /**
     * 样式白名单共 31 项：iconSize、iconPos 是旧配置里还在用的键，必须留着；
     * dot 与 dotColor 是格子文字前的色点，纯文字与状态标签共用；
     * paddingX、paddingY 是横竖分开的内边距，padding 是存量的四边同值写法；
     * textBg 是包住色点与文字这一组的底色，textPadX、textPadY、textRadius 是它自己的内边距与圆角
     */
    private static final Set<String> STYLE_KEYS = new HashSet<>(List.of(
            "bg", "color", "border", "borderWidth", "borderStyle", "radius",
            "icon", "iconColor", "iconSize", "iconPos", "gap", "gapY", "padding", "paddingX", "paddingY",
            "size", "weight", "align", "badge", "underline", "strike", "italic",
            "borderTop", "borderRight", "borderBottom", "borderLeft", "dot", "dotColor",
            "textBg", "textPadX", "textPadY", "textRadius"));

    /**
     * 列级外观认这十一项：背景、边框色、粗细、线型、圆角、四边开关，以及横竖两个方向的内边距。
     * 内边距画在包住内容的容器或单元格上，能把内容从边框边缘推开；字号、文字色这类只管格子内部的键
     * 放到列上不会有效果，直接拒收，免得存进库又渲染不出来。
     */
    private static final Set<String> COLUMN_STYLE_KEYS = new HashSet<>(List.of(
            "bg", "border", "borderWidth", "borderStyle", "radius",
            "borderTop", "borderRight", "borderBottom", "borderLeft", "paddingX", "paddingY"));

    /**
     * 控件参数白名单，按控件分开；没列在这里的键一律拒绝
     */
    private static final Map<String, Set<String>> CONTROL_PROP_KEYS = Map.of(
            "text", Set.of(),
            // dot 是旧的色点开关，现已挪到格子样式；留着只为读得懂存量数据
            "tag", Set.of("tone", "tagMap", "fromField", "dot", "outline"),
            "progress", Set.of("max", "maxField", "showText"),
            "avatar", Set.of("size", "shape", "bg", "bgAlpha", "fill", "extract", "coreField", "avatarOnly", "imageField"),
            "link", Set.of("hrefTemplate", "target"),
            "image", Set.of("width", "height"));

    /**
     * 状态标签的语义色
     */
    private static final Set<String> TAG_TONES = new HashSet<>(List.of("info", "success", "warning", "danger"));

    /**
     * 条件组的连接方式
     */
    private static final Set<String> LOGIC_MODES = new HashSet<>(List.of("all", "any"));

    /**
     * 网格、条件与文本长度的上限
     */
    private static final int ROWS_MAX = 20;
    private static final int COLUMNS_MAX = 8;
    private static final int CELLS_MAX = 160;
    private static final int COND_ITEMS_MAX = 10;
    private static final int EMPTY_TEXT_MAX = 20;
    private static final int FIXED_TEXT_MAX = 200;
    private static final int TAG_MAP_MAX = 2000;
    private static final int HREF_TEMPLATE_MAX = 500;

    /**
     * 字段名长度上限，头像的核心字字段与图片字段共用
     */
    private static final int FIELD_NAME_MAX = 64;

    @Autowired
    private STableColumnConfigMapper mapper;

    @Autowired
    private STableConfigMapper sTableConfigMapper;

    @Autowired
    private STableAutoCodeServiceImpl autoCode;

    @Autowired
    private STableColumnConfigDetailMapper detailMapper;

    @Autowired
    private SPagesMapper sPagesMapper;

    @Autowired
    private ISTableColumnRenderService renderService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<STableColumnConfigVo> list(STableColumnConfigVo vo) {
        Long staffId = SecurityUtil.getStaff_id();
        if (staffId == null) {
            // 取不到登录员工时没有可读的范围，按没保存过列设置处理
            return new ArrayList<>();
        }
        List<STableColumnConfigVo> result = listForStaff(vo, staffId);
        // 本人从未保存过列配置时使用页面系统默认列；已经有个人配置的仍以自己的为准
        if (result.isEmpty() && !SYSTEM_DEFAULT_STAFF_ID.equals(staffId)) {
            result = listForStaff(vo, SYSTEM_DEFAULT_STAFF_ID);
        }
        return result;
    }

    /**
     * 读取指定员工在某页的列配置。主表配置一次查出，分组子列再按 config_id 单独补上。
     */
    private List<STableColumnConfigVo> listForStaff(STableColumnConfigVo vo, Long staffId) {
        List<STableColumnConfigVo> result = mapper.listWithDetails(vo, staffId);
        if (result == null) {
            return new ArrayList<>();
        }
        for (STableColumnConfigVo item : result) {
            item.setRender(toRenderVo(item.getPanel_json(), item.getDbversion()));
            if (item.getIs_group() != null && item.getIs_group() == 1) {
                item.setGroupChildren(toGroupChildren(mapper.listGroupChildren(item.getId(), staffId)));
            }
        }
        return result;
    }

    /**
     * 把明细表的子列数据装成主表 VO。
     * 前端按同一种列结构渲染普通列与分组子列，所以这里统一成主表 VO；
     * 明细表没有固定位置和系统列标记，转换后这两项为空。
     */
    private List<STableColumnConfigVo> toGroupChildren(List<STableColumnConfigDetailVo> details) {
        List<STableColumnConfigVo> children = new ArrayList<>();
        if (details == null || details.isEmpty()) {
            return children;
        }
        for (STableColumnConfigDetailVo detail : details) {
            STableColumnConfigVo child = new STableColumnConfigVo();
            child.setId(detail.getId());
            child.setTable_code(detail.getTable_code());
            child.setTable_id(detail.getTable_id());
            child.setName(detail.getName());
            child.setLabel(detail.getLabel());
            child.setIs_enable(detail.getIs_enable());
            child.setIs_delete(detail.getIs_delete());
            child.setSort(detail.getSort());
            child.setColumn_type(detail.getColumn_type());
            child.setRender(toRenderVo(detail.getPanel_json(), detail.getDbversion()));
            children.add(child);
        }
        return children;
    }

    /**
     * 没有版本号时装编排，库里的版本由调用方另行给出。
     *
     * @param panelJson - 编排原文，模板列没有编排时为 null
     * @returns 没有编排时返回 null
     */
    private STableColumnRenderVo toRenderVo(String panelJson) {
        return toRenderVo(panelJson, null);
    }

    /**
     * 把库里的编排原文转成前端要的结构。
     * 解析不了时保留原文与原因，前端照常显示这一列，只是不允许进入设计器。
     *
     * <p>读出的 dbversion 一并带出去，前端保存时原样带回，服务端拿它做条件更新。
     *
     * @param panelJson - 编排原文，模板列没有编排时为 null
     * @param dbversion - 编排行当前的数据版本，没有编排行时为 null
     * @returns 没有编排时返回 null，这样出参里不会多出一个空对象
     */
    private STableColumnRenderVo toRenderVo(String panelJson, Integer dbversion) {
        if (panelJson == null || panelJson.isEmpty()) {
            return null;
        }
        STableColumnRenderVo renderVo = new STableColumnRenderVo();
        renderVo.setDbversion(dbversion);
        Object panel;
        try {
            panel = JSON.parse(panelJson);
        } catch (Exception e) {
            // 结构损坏：连 JSON 都不成立，原文留着给前端排障
            renderVo.setPanel(null);
            renderVo.setRawPanel(panelJson);
            renderVo.setReadError("该列配置无法解析");
            return renderVo;
        }
        if (isLegacyPanel(panel)) {
            // 清理脚本没执行时库里还是旧结构：不猜着兼容，直接告知删除后重配，前端据此禁编辑与保存
            renderVo.setPanel(null);
            renderVo.setRawPanel(panelJson);
            renderVo.setReadError("该列配置来自旧结构，请删除后重新配置");
            return renderVo;
        }
        renderVo.setPanel(panel);
        return renderVo;
    }

    /**
     * 判断解析出来的编排是不是旧结构。
     *
     * <p>新结构只有一层：kind、rows、widths、cells、calcs、sort；所以没有 cells 数组，
     * 或者还带着 canvas、rules、groups、version 这些旧字段的，都是改造前落库的数据。
     *
     * @param panel - 解析后的编排对象
     * @returns 是旧结构（或根本不是对象）时返回 true
     */
    private boolean isLegacyPanel(Object panel) {
        if (!(panel instanceof JSONObject)) {
            return true;
        }
        JSONObject obj = (JSONObject) panel;
        if (!(obj.get("cells") instanceof JSONArray)) {
            return true;
        }
        return obj.containsKey("canvas") || obj.containsKey("rules")
            || obj.containsKey("groups") || obj.containsKey("version");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public STableColumnSaveResultVo saveListAndReturn(List<STableColumnConfigVo> list) {
        if (list == null || list.isEmpty()) {
            throw new RuntimeException("保存列配置为空，请刷新页面后重试");
        }

        // 页面标识只从列表首项取：一次保存就是一个页面的整份配置
        SaveContext ctx = prepareSave(list, list.get(0).getPage_code());
        writeColumns(ctx);
        writePanels(ctx);

        STableColumnSaveResultVo result = new STableColumnSaveResultVo();
        // 事务内读回最终列，前端不再单独查询去猜列名与顺序
        result.setColumns(list(pageCodeVo(ctx.getPageCode())));
        result.setCreatedMappings(ctx.getCreatedMappings());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public STableColumnSaveResultVo saveSystemDefaultAndReturn(List<STableColumnConfigVo> list) {
        if (list == null || list.isEmpty()) {
            throw new RuntimeException("保存系统默认列数据为空，请刷新页面后重试");
        }
        Long staffId = currentStaffId();
        String pageCode = list.get(0).getPage_code();
        SaveContext defaultCtx = prepareSave(list, pageCode, SYSTEM_DEFAULT_STAFF_ID);
        writeColumns(defaultCtx);
        // 提交内容来自当前员工自己的列配置，编排版本也属于该员工，不能拿来约束系统默认编排的更新
        defaultCtx.getPanelDbversionByName().clear();
        writePanels(defaultCtx);

        // 同时写入当前员工，避免保存后页面仍显示旧配置；其他已有个人配置的员工不受影响
        writePreparedToStaff(defaultCtx, staffId);
        STableColumnSaveResultVo result = new STableColumnSaveResultVo();
        result.setColumns(list(pageCodeVo(pageCode)));
        result.setCreatedMappings(defaultCtx.getCreatedMappings());
        return result;
    }

    /**
     * 把已经校验、整理好的列与编排写入指定员工，覆盖该员工原有的列配置。
     * 复制时不带默认列的编排版本号，更新目标员工既有编排时按目标员工库里的版本校验。
     */
    private void writePreparedToStaff(SaveContext source, Long staffId) {
        SaveContext target = new SaveContext();
        target.setPageCode(source.getPageCode());
        target.setTableCode(source.getTableCode());
        target.setTableId(source.getTableId());
        target.setStaffId(staffId);
        target.setList(new ArrayList<>(source.getList()));
        target.getPanelByName().putAll(source.getPanelByName());
        writeColumns(target, null);
        writePanels(target);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<STableColumnConfigVo> resetTableColumnsAndReturn(List<STableColumnConfigVo> configs, String pageCode) {
        if (configs == null || configs.isEmpty()) {
            throw new RuntimeException("重置配置数据不能为空");
        }

        Long staffId = currentStaffId();
        List<STableColumnConfigVo> systemDefaults = listForStaff(pageCodeVo(pageCode), SYSTEM_DEFAULT_STAFF_ID);
        if (!systemDefaults.isEmpty()) {
            // 有系统默认列时按默认快照重建个人配置，隐藏状态、自定义列、列名称与编排都以默认数据为准
            SaveContext defaultCtx = prepareSave(systemDefaults, pageCode, SYSTEM_DEFAULT_STAFF_ID);
            writePreparedToStaff(defaultCtx, staffId);
            return list(pageCodeVo(pageCode));
        }

        // 重置只收模板列：模板组里新增过的自定义子列不在其中，随重置一起删掉
        for (STableColumnConfigVo config : configs) {
            assertTemplateNode(config);
            if (config.getGroupChildren() != null) {
                for (STableColumnConfigVo child : config.getGroupChildren()) {
                    assertTemplateNode(child);
                }
            }
        }

        SaveContext ctx = prepareSave(configs, pageCode);

        // 固定位置是使用者自己设过的，删之前按列名留一份，写回时认领
        Map<String, STableColumnConfigVo> oldFixedSetting = readFixedSetting(ctx.getPageCode(), ctx.getStaffId());

        // 编排只删非系统列：系统列重置后仍在表里，它的编排要跟着留着，否则列还在、内容没了
        renderService.removeUnused(ctx.getTableCode(), systemColumnNames(ctx));
        writeColumns(ctx, oldFixedSetting);
        return list(pageCodeVo(ctx.getPageCode()));
    }

    /**
     * 取本次要保留的系统列列名，重置时用它决定哪些编排不删。
     */
    private List<String> systemColumnNames(SaveContext ctx) {
        List<String> names = new ArrayList<>();
        for (STableColumnConfigVo row : ctx.getOldByName().values()) {
            if (Boolean.TRUE.equals(row.getIs_system())) {
                names.add(row.getName());
            }
        }
        return names;
    }

    /**
     * 重置只接受模板节点，自定义列由前端从重置请求里剔除。
     */
    private void assertTemplateNode(STableColumnConfigVo node) {
        String name = node == null ? null : node.getName();
        if (name != null && (name.startsWith(NAME_PREFIX_LEAF) || name.startsWith(NAME_PREFIX_GROUP))) {
            throw new RuntimeException("重置只接受模板列，请刷新页面后重试");
        }
    }

    /**
     * 按页面编号取表格配置，没有就新登记一条，页面名称从 s_pages 里取。
     */
    private STableConfigVo getTableConfigForReset(String pageCode) {
        STableColumnConfigVo searchVo = new STableColumnConfigVo();
        searchVo.setPage_code(pageCode);
        STableConfigVo tableConfig = sTableConfigMapper.get(searchVo);
        if (tableConfig != null) {
            return tableConfig;
        }

        String pageName = "";
        SPagesVo pageInfo = sPagesMapper.selectByCode(pageCode);
        if (pageInfo != null && pageInfo.getName() != null) {
            pageName = pageInfo.getName();
        }

        STableConfigEntity newTableConfig = new STableConfigEntity();
        newTableConfig.setCode(autoCode.autoCode().getCode());
        newTableConfig.setName(pageName);
        newTableConfig.setPage_code(pageCode);
        // type=1 表示这是列配置页面
        newTableConfig.setType("1");
        sTableConfigMapper.insert(newTableConfig);

        STableConfigVo created = new STableConfigVo();
        created.setId(newTableConfig.getId());
        created.setCode(newTableConfig.getCode());
        created.setName(newTableConfig.getName());
        created.setPage_code(newTableConfig.getPage_code());
        created.setType(newTableConfig.getType());
        return created;
    }

    /**
     * 按页面读出当前员工本人各列现在的固定位置和系统列标记，键是列名。
     * 重置会先删后插，删之前把这两项留一份，插的时候按列名认领回去。
     *
     * @param pageCode - 页面标识
     * @param staffId - 当前员工ID，只留当前员工自己的设置
     */
    private Map<String, STableColumnConfigVo> readFixedSetting(String pageCode, Long staffId) {
        Map<String, STableColumnConfigVo> setting = new HashMap<>();
        STableColumnConfigVo query = new STableColumnConfigVo();
        query.setPage_code(pageCode);
        List<STableColumnConfigVo> rows = mapper.listWithDetails(query, staffId);
        if (rows == null) {
            return setting;
        }
        for (STableColumnConfigVo row : rows) {
            STableColumnConfigVo keep = new STableColumnConfigVo();
            keep.setFix(row.getFix());
            keep.setPin(row.getPin());
            // 同一页允许有重名列（创建人与更新人都是 c_name），先出现的那行保留固定位置，
            // 后面的不覆盖，免得把另一列的固定位置套到这一列上
            setting.putIfAbsent(row.getName(), keep);
        }
        return setting;
    }

    /**
     * 删除整页里当前员工本人的列配置：先删分组子列，再删主表。
     * 子列必须先删，主表删了就拿不到 config_id，明细会变成没有父行的野行。
     *
     * @param pageCode - 页面标识
     * @param staffId - 当前员工ID，只删本人的行，别人的配置不动
     */
    private void deleteUserConfigData(String pageCode, Long staffId) {
        STableColumnConfigVo queryCondition = new STableColumnConfigVo();
        queryCondition.setPage_code(pageCode);
        List<STableColumnConfigVo> existingConfigs = mapper.list(queryCondition, staffId);

        if (existingConfigs != null) {
            for (STableColumnConfigVo config : existingConfigs) {
                if (config.getIs_group() != null && config.getIs_group() == 1) {
                    QueryWrapper<STableColumnConfigDetailEntity> detailWrapper = new QueryWrapper<>();
                    detailWrapper.eq("config_id", config.getId());
                    detailMapper.delete(detailWrapper);
                }
            }
        }

        if (existingConfigs != null && !existingConfigs.isEmpty()) {
            List<Integer> configIds = existingConfigs.stream().map(STableColumnConfigVo::getId).toList();
            mapper.deleteBatchIds(configIds);
        }
    }

    /**
     * 归整列性质：自定义列原样保留，分组父列固定算非数据列，其余只认 1，其他值一律按数据列处理。
     *
     * @param value - 前端提交的列性质，可能为空
     * @param isGroup - 是否分组父列，1 表示是
     * @returns 0 数据列可以导出，1 非数据列导出跳过，2 用户自定义列
     */
    private String normalizeColumnType(String value, Integer isGroup) {
        String trimmed = value == null ? null : value.trim();
        if (COLUMN_TYPE_CUSTOM.equals(trimmed)) {
            return COLUMN_TYPE_CUSTOM;
        }
        if (isGroup != null && isGroup == 1) {
            return "1";
        }
        return "1".equals(trimmed) ? "1" : "0";
    }

    /**
     * 比对库里的列配置与前端表格当前的列。
     * 表格里多出配置没有的列、或配置里的列表格已经没有了，都算有变化，前端据此提示使用者确认一次列配置。
     * 系统列（序号、操作）由前端固定提供，自定义列只在自己那一页存在，都不参与比对。
     */
    @Override
    public STableColumnCheckVo check(STableColumnCheckVo vo) {
        STableColumnCheckVo result = new STableColumnCheckVo();
        List<String> currentColumns = vo == null || vo.getCurrent_columns() == null
                ? new ArrayList<>()
                : vo.getCurrent_columns();
        result.setPage_code(vo == null ? null : vo.getPage_code());
        result.setCurrent_columns(currentColumns);
        result.setAdded(new ArrayList<>());
        result.setRemoved(new ArrayList<>());
        result.setChanged(false);

        if (vo == null || vo.getPage_code() == null || vo.getPage_code().isEmpty()) {
            return result;
        }

        List<STableColumnConfigVo> rows = list(pageCodeVo(vo.getPage_code()));
        if (rows == null || rows.isEmpty()) {
            // 这一页还没登记过列配置，第一次打开弹窗会自己登记，不算列有变化
            return result;
        }

        List<String> configured = new ArrayList<>();
        for (STableColumnConfigVo row : rows) {
            if (Boolean.TRUE.equals(row.getFix())) {
                continue;
            }
            // 自定义列不来自表格模板，模板增删比对里没有它，跳过才不会被判成已消失
            if (COLUMN_TYPE_CUSTOM.equals(row.getColumn_type())) {
                continue;
            }
            if (row.getIs_group() != null && row.getIs_group() == 1
                    && row.getGroupChildren() != null && !row.getGroupChildren().isEmpty()) {
                for (STableColumnConfigVo child : row.getGroupChildren()) {
                    if (COLUMN_TYPE_CUSTOM.equals(child.getColumn_type())) {
                        continue;
                    }
                    configured.add(child.getName());
                }
            } else {
                configured.add(row.getName());
            }
        }

        for (String name : currentColumns) {
            if (!configured.contains(name)) {
                result.getAdded().add(name);
            }
        }
        for (String name : configured) {
            if (!currentColumns.contains(name)) {
                result.getRemoved().add(name);
            }
        }

        // 顺序不参与比对：页面上的先后本来就跟着保存的配置走，把顺序算进验证会让每页都提示有变化
        result.setChanged(!result.getAdded().isEmpty() || !result.getRemoved().isEmpty());
        return result;
    }

    /**
     * 保存与重置共用的准备步骤：定表、加锁、补列名、收编排。
     *
     * @param list - 前端提交的列树，分组父列的 groupChildren 是它自己的子列
     * @param pageCode - 页面标识，/save 取列表首项，/reset 取请求体
     * @returns 后续两步写入要用的上下文
     */
    private SaveContext prepareSave(List<STableColumnConfigVo> list, String pageCode) {
        return prepareSave(list, pageCode, currentStaffId());
    }

    /**
     * 以指定员工身份准备保存。系统默认列固定写入员工ID 0，普通保存与重置写入当前登录员工。
     */
    private SaveContext prepareSave(List<STableColumnConfigVo> list, String pageCode, Long staffId) {
        if (pageCode == null || pageCode.isEmpty()) {
            // 没带页面编号时，保存会凭空新建一套表格配置，等于写进了别的页面，必须拦住
            throw new RuntimeException("保存列配置缺少 page_code，请刷新页面后重试");
        }

        STableConfigVo tableConfig = getTableConfigForReset(pageCode);
        // 同一页的保存与重置排成队列，不同页面取的是不同行，互不影响
        sTableConfigMapper.lockByPageCode(pageCode);

        SaveContext ctx = new SaveContext();
        ctx.setPageCode(pageCode);
        ctx.setTableCode(tableConfig.getCode());
        ctx.setTableId(tableConfig.getId());
        ctx.setStaffId(staffId);
        // 拷一份再改：补插系统列会往列表末尾追加，不改动调用方传进来的那份
        ctx.setList(new ArrayList<>(list));
        readOldRows(ctx);

        Set<String> clientKeys = new HashSet<>();
        for (STableColumnConfigVo node : list) {
            prepareNode(node, null, ctx, clientKeys);
            if (node.getIs_group() != null && node.getIs_group() == 1 && node.getGroupChildren() != null) {
                // 只支持一层子列，子列不再往下展开
                for (STableColumnConfigVo child : node.getGroupChildren()) {
                    prepareNode(child, node.getName(), ctx, clientKeys);
                }
            }
        }
        backfillSystemColumns(ctx);
        return ctx;
    }

    /**
     * 读这一页当前员工本人的旧列行，按列名留一份。
     *
     * <p>保存会先删后插，删之前把旧行读出来，后面用它认领前端没带过来的系统列标记。
     */
    private void readOldRows(SaveContext ctx) {
        STableColumnConfigVo query = new STableColumnConfigVo();
        query.setPage_code(ctx.getPageCode());
        List<STableColumnConfigVo> rows = mapper.listWithDetails(query, ctx.getStaffId());
        if (rows == null) {
            return;
        }
        for (STableColumnConfigVo row : rows) {
            // 同一页允许有重名列，先出现的那行说了算
            ctx.getOldByName().putIfAbsent(row.getName(), row);
        }
    }

    /**
     * 补插系统列：库里 is_system = 1 的行如果这次请求没带，按旧值追加到列表末尾。
     *
     * <p>系统列由程序预置、使用者不能删除，前端漏传时不能因此丢掉；旧值里的
     * sort、显示状态、固定位置、编排一律沿用，其中编排不在请求里，写编排时按列名保留。
     *
     * @param ctx - 保存上下文，列树会就地补上缺的系统列
     */
    private void backfillSystemColumns(SaveContext ctx) {
        Set<String> submitted = new HashSet<>();
        for (STableColumnConfigVo node : ctx.getList()) {
            submitted.add(node.getName());
            if (node.getGroupChildren() != null) {
                for (STableColumnConfigVo child : node.getGroupChildren()) {
                    submitted.add(child.getName());
                }
            }
        }
        for (STableColumnConfigVo old : ctx.getOldByName().values()) {
            if (!Boolean.TRUE.equals(old.getIs_system()) || submitted.contains(old.getName())) {
                continue;
            }
            STableColumnConfigVo keep = new STableColumnConfigVo();
            keep.setName(old.getName());
            keep.setLabel(old.getLabel());
            keep.setColumn_type(COLUMN_TYPE_CUSTOM);
            keep.setIs_system(true);
            keep.setFix(old.getFix());
            keep.setPin(old.getPin());
            keep.setSort(old.getSort());
            keep.setSort_dir(old.getSort_dir());
            keep.setIs_enable(old.getIs_enable());
            keep.setIs_delete(old.getIs_delete());
            ctx.getList().add(keep);
        }
    }

    /**
     * 处理单个列节点：归一列性质，补自定义列的列名，收编排。
     *
     * @param node - 列节点，处理后就地带回最终的值
     * @param parentName - 所属分组父列的列名，顶级列传 null
     * @param ctx - 保存上下文，新列名与编排写进去
     * @param clientKeys - 本次请求已用过的临时标识，重复就拒绝
     */
    private void prepareNode(STableColumnConfigVo node, String parentName, SaveContext ctx, Set<String> clientKeys) {
        if (node == null) {
            return;
        }
        node.setColumn_type(normalizeColumnType(node.getColumn_type(), node.getIs_group()));

        if (!COLUMN_TYPE_CUSTOM.equals(node.getColumn_type())) {
            // 模板列不带编排，即使前端误传也不写；系统列标记只管自定义列
            node.setRender(null);
            node.setIs_system(false);
            return;
        }

        assertLabel(node.getLabel());

        String name = node.getName() == null ? "" : node.getName().trim();
        boolean created = name.isEmpty();
        if (created) {
            String clientKey = node.getClient_key() == null ? "" : node.getClient_key().trim();
            if (clientKey.isEmpty()) {
                throw new RuntimeException("新增列的临时标识缺失，请刷新页面后重试");
            }
            if (!clientKeys.add(clientKey)) {
                throw new RuntimeException("新增列的临时标识重复，请刷新页面后重试");
            }
            name = generateColumnName(node.getIs_group() != null && node.getIs_group() == 1);
        } else {
            // 已有列只能用本表登记过的列名，避免借保存改动别的页面的列
            String owner = mapper.selectNameByTableCode(ctx.getTableCode(), name);
            if (owner == null) {
                throw new RuntimeException("列名不属于当前页面，请刷新页面后重试");
            }
        }
        node.setName(name);
        applySystemFlag(node, ctx);

        if (created) {
            // 只有这次新生成的列名才回给前端做配对，已有列不需要
            STableColumnCreatedMappingVo mapping = new STableColumnCreatedMappingVo();
            mapping.setClient_key(node.getClient_key());
            mapping.setName(name);
            mapping.setParent_name(parentName);
            ctx.getCreatedMappings().add(mapping);
        }

        String panelJson = validateAndSerializePanel(node.getRender());
        if (panelJson != null) {
            ctx.getPanelByName().put(name, panelJson);
            // 前端带回的版本号一起收着，写编排时拿它做条件更新，期间被他人改过就报冲突
            ctx.getPanelDbversionByName().put(name,
                    node.getRender() == null ? null : node.getRender().getDbversion());
        }
    }

    /**
     * 归整系统列标记：只有自定义列可能是系统列，前端没带时按旧行同名值认领。
     *
     * <p>请求里明确带了值就以请求为准，避免把使用者正常提交的自定义列改成系统列。
     */
    private void applySystemFlag(STableColumnConfigVo node, SaveContext ctx) {
        if (node.getIs_system() != null) {
            node.setIs_system(Boolean.TRUE.equals(node.getIs_system()));
            return;
        }
        STableColumnConfigVo old = ctx.getOldByName().get(node.getName());
        node.setIs_system(old != null && Boolean.TRUE.equals(old.getIs_system()));
    }

    /**
     * 列名称的字符数限制，与列配置表字段长度对齐。
     */
    private void assertLabel(String label) {
        int length = label == null ? 0 : label.trim().length();
        if (length == 0 || length > LABEL_MAX_LENGTH) {
            throw new RuntimeException("列名称长度不对，请控制在 1 到 " + LABEL_MAX_LENGTH + " 个字符");
        }
    }

    /**
     * 生成自定义列列名：前缀加 32 位小写十六进制，长度不超过列名字段上限。
     */
    private String generateColumnName(boolean group) {
        String hex = UUID.randomUUID().toString().replace("-", "").toLowerCase();
        return (group ? NAME_PREFIX_GROUP : NAME_PREFIX_LEAF) + hex;
    }

    /**
     * 校验编排结构并序列化，模板列与空编排返回 null。
     *
     * @param render - 前端提交的编排对象
     * @returns 序列化后的 JSON，没有编排时为 null
     */
    /**
     * 校验编排结构并序列化，空编排返回 null。
     *
     * @param render - 前端提交的编排对象
     * @returns 序列化后的 JSON，没有编排时为 null
     */
    private String validateAndSerializePanel(STableColumnRenderVo render) {
        if (render == null || render.getPanel() == null) {
            return null;
        }
        if (!(render.getPanel() instanceof Map)) {
            throw new RuntimeException("列配置格式不支持，请刷新页面后重试");
        }
        return validateAndSerializePanel(JSON.parseObject(JSON.toJSONString(render.getPanel())));
    }

    /**
     * 校验编排结构并序列化：单一结构，没有版本分支。
     *
     * @param panel - 前端提交的编排对象
     * @returns 序列化后的 JSON
     */
    private String validateAndSerializePanel(JSONObject panel) {
        validatePanelShape(panel);
        String panelJson = panel.toJSONString();
        int bytes = panelJson.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > PANEL_MAX_BYTES) {
            throw new RuntimeException("该列配置过大，请精简后再保存");
        }
        return panelJson;
    }

    /**
     * 顶层形状：kind 必须是 layout，rows/widths/cells 直接挂在顶层。
     *
     * 不认 version，也没有 canvas 这一层——带着它们来的一定是旧结构，直接拒绝而不是猜着兼容。
     */
    private void validatePanelShape(JSONObject panel) {
        if (panel == null || !"layout".equals(panel.getString("kind"))) {
            throw new RuntimeException("列配置格式不支持，请刷新页面后重试");
        }
        if (panel.containsKey("version") || panel.containsKey("canvas")) {
            throw new RuntimeException("列配置格式不支持，请刷新页面后重试");
        }

        Set<String> calcNames = validateCalcs(panel.getJSONArray("calcs"));
        validateCanvas(panel, calcNames);
        validateSort(panel.getJSONObject("sort"));
        // 外观作用层：整列连成一块，或每个格子各自一块；缺省按整列
        String styleScope = panel.getString("styleScope");
        if (styleScope != null && !"column".equals(styleScope) && !"cell".equals(styleScope)) {
            throw new RuntimeException("外观范围不支持：" + styleScope);
        }
        // 列外观只收外观相关项；格子那套字号、内边距放到列上不生效
        validateColumnStyle(panel.getJSONObject("style"));
    }

    /**
     * 校验计算列：名称唯一、表达式长度与语法、引用存在且不套环。
     *
     * @returns 已登记的计算列名称，供单元格内容来源与条件左右值使用
     */
    private Set<String> validateCalcs(JSONArray calcs) {
        Set<String> names = new LinkedHashSet<>();
        if (calcs == null) {
            return names;
        }
        Map<String, String> expressionByName = new HashMap<>();
        for (int i = 0; i < calcs.size(); i++) {
            JSONObject calc = calcs.getJSONObject(i);
            if (calc == null) {
                continue;
            }
            String name = calc.getString("name");
            String expression = calc.getString("expression");
            if (name == null || name.trim().isEmpty()) {
                throw new RuntimeException("计算列名称不能为空");
            }
            if (!names.add(name)) {
                throw new RuntimeException("计算列名称重复：" + name);
            }
            if (expression == null || expression.trim().isEmpty()) {
                throw new RuntimeException("计算列表达式不能为空：" + name);
            }
            if (expression.length() > FORMULA_MAX_LENGTH) {
                throw new RuntimeException("公式过长，最多 " + FORMULA_MAX_LENGTH + " 字符：" + name);
            }
            String format = calc.getString("format");
            if (format != null && !PANEL_FORMATS.contains(format)) {
                throw new RuntimeException("计算列格式不支持：" + format);
            }
            // 语法与函数白名单用同一份解析器，前端能编过的这里才编得过
            try {
                FormulaEvaluator.checkSyntax(expression);
            } catch (RuntimeException ex) {
                throw new RuntimeException("公式写法不支持：" + name + "（" + ex.getMessage() + "）");
            }
            expressionByName.put(name, expression);
        }

        // 引用必须是已登记的计算列，并且不能互相套成环
        for (Map.Entry<String, String> entry : expressionByName.entrySet()) {
            for (String reference : readBracketNames(entry.getValue())) {
                if (expressionByName.containsKey(reference)) {
                    List<String> path = new ArrayList<>();
                    path.add(entry.getKey());
                    assertNoCycle(entry.getKey(), reference, expressionByName, path);
                }
            }
        }
        return names;
    }

    /**
     * 从公式里取出方括号里的名字，无括号时返回空集合。
     */
    private Set<String> readBracketNames(String expression) {
        Set<String> names = new LinkedHashSet<>();
        int from = 0;
        while (true) {
            int start = expression.indexOf('[', from);
            if (start < 0) {
                break;
            }
            int end = expression.indexOf(']', start);
            if (end < 0) {
                break;
            }
            String name = expression.substring(start + 1, end).trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
            from = end + 1;
        }
        return names;
    }

    /**
     * 顺着计算列之间的引用往下走，走回起点就是套环，报错带上整条引用链。
     */
    private void assertNoCycle(String origin, String current, Map<String, String> expressionByName, List<String> path) {
        if (current.equals(origin)) {
            List<String> chain = new ArrayList<>(path);
            chain.add(origin);
            throw new RuntimeException("计算列之间互相引用：" + String.join(" -> ", chain));
        }
        if (path.contains(current)) {
            return;
        }
        path.add(current);
        String expression = expressionByName.get(current);
        if (expression != null) {
            for (String reference : readBracketNames(expression)) {
                if (expressionByName.containsKey(reference)) {
                    assertNoCycle(origin, reference, expressionByName, path);
                }
            }
        }
        path.remove(path.size() - 1);
    }

    /**
     * 校验网格：行 1-20、列 1-8、格不超过 160、单元格铺满不重叠、每格配置合法。
     */
    private void validateCanvas(JSONObject panel, Set<String> calcNames) {
        Integer rows = panel.getInteger("rows");
        if (rows == null || rows < 1) {
            throw new RuntimeException("网格行数不正，请刷新页面后重试");
        }
        if (rows > ROWS_MAX) {
            throw new RuntimeException("网格行数超过 " + ROWS_MAX + " 行，请精简后再保存：" + rows);
        }
        JSONArray widths = panel.getJSONArray("widths");
        if (widths == null || widths.isEmpty()) {
            throw new RuntimeException("网格列宽不正，请刷新页面后重试");
        }
        int columns = widths.size();
        if (columns > COLUMNS_MAX) {
            throw new RuntimeException("网格列数超过 " + COLUMNS_MAX + " 列，请精简后再保存：" + columns);
        }
        for (int i = 0; i < columns; i++) {
            Number width = widths.getDouble(i);
            if (width == null || width.doubleValue() < 0.2 || width.doubleValue() > 10) {
                throw new RuntimeException("网格列宽必须在 0.2 到 10 之间：" + widths.get(i));
            }
        }

        JSONArray cells = panel.getJSONArray("cells");
        if (cells == null) {
            throw new RuntimeException("网格缺少单元格定义，请刷新页面后重试");
        }
        if (cells.size() > CELLS_MAX) {
            throw new RuntimeException("单元格超过 " + CELLS_MAX + " 个，请精简后再保存：" + cells.size());
        }

        // 逐格记账，被占用两次就说明单元格重叠
        boolean[][] occupied = new boolean[rows + 1][columns + 1];
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < cells.size(); i++) {
            JSONObject cell = cells.getJSONObject(i);
            if (cell == null) {
                continue;
            }
            String id = cell.getString("id");
            if (id == null || id.trim().isEmpty()) {
                throw new RuntimeException("单元格缺少 id，请刷新页面后重试");
            }
            if (!ids.add(id)) {
                throw new RuntimeException("单元格 id 重复：" + id);
            }
            Integer row = cell.getInteger("r");
            Integer column = cell.getInteger("c");
            Integer rowSpan = cell.getInteger("rs");
            Integer columnSpan = cell.getInteger("cs");
            int span = rowSpan == null ? 1 : rowSpan;
            if (row == null || column == null || columnSpan == null
                    || row < 1 || column < 1 || columnSpan < 1 || span < 1
                    || row + span - 1 > rows || column + columnSpan - 1 > columns) {
                throw new RuntimeException("网格单元格超出范围，请刷新页面后重试");
            }
            // 纵向跨行是同一格在自己的网格里占多行，与「一行一条数据」不冲突
            for (int rr = row; rr < row + span; rr++) {
                for (int c = column; c < column + columnSpan; c++) {
                    if (occupied[rr][c]) {
                        throw new RuntimeException("第 " + rr + " 行第 " + c + " 列被重复占用");
                    }
                    occupied[rr][c] = true;
                }
            }
            validateCellConfig(cell.getJSONObject("config"), calcNames);
        }

        for (int r = 1; r <= rows; r++) {
            for (int c = 1; c <= columns; c++) {
                if (!occupied[r][c]) {
                    throw new RuntimeException("第 " + r + " 行第 " + c + " 列没有定义内容");
                }
            }
        }
    }

    /**
     * 校验单元格配置：config 为 null 是「清空内容」的空格子，允许保存；
     * 非 null 时必须是 {cond, t, f}，t 必填、f 可空。
     */
    private void validateCellConfig(JSONObject config, Set<String> calcNames) {
        if (config == null) {
            return;
        }
        for (String key : config.keySet()) {
            if (!"cond".equals(key) && !"t".equals(key) && !"f".equals(key)) {
                throw new RuntimeException("单元格配置不支持：" + key);
            }
        }
        validateCond(config.getJSONObject("cond"), calcNames);
        JSONObject whenTrue = config.getJSONObject("t");
        if (whenTrue == null) {
            throw new RuntimeException("单元格缺少显示配置（t），请刷新页面后重试");
        }
        validateVariant(whenTrue, calcNames);
        validateVariant(config.getJSONObject("f"), calcNames);
    }

    /**
     * 校验一套内容配置：来源、控件、控件参数、溢出方式、格式与样式。
     */
    private void validateVariant(JSONObject variant, Set<String> calcNames) {
        if (variant == null) {
            return;
        }
        String kind = variant.getString("kind");
        if (kind == null || !PANEL_KINDS.contains(kind)) {
            throw new RuntimeException("单元格内容来源不支持：" + kind);
        }
        String value = variant.getString("value");
        if ("field".equals(kind) && (value == null || value.trim().isEmpty())) {
            throw new RuntimeException("单元格引用的字段不能为空");
        }
        if ("calc".equals(kind) && (value == null || !calcNames.contains(value))) {
            throw new RuntimeException("引用了不存在的计算列：" + value);
        }
        if ("fixed".equals(kind)) {
            String text = variant.getString("text");
            if (text == null || text.trim().isEmpty()) {
                throw new RuntimeException("固定文字内容不能为空");
            }
            if (text.length() > FIXED_TEXT_MAX) {
                throw new RuntimeException("固定文字过长，最多 " + FIXED_TEXT_MAX + " 字符：" + text.length());
            }
        }
        String control = variant.getString("control");
        if (control == null || !CONTROL_KINDS.contains(control)) {
            throw new RuntimeException("单元格控件不支持：" + control);
        }
        validateControlProps(control, variant.getJSONObject("controlProps"));
        String wrap = variant.getString("wrap");
        if (wrap != null && !WRAP_MODES.contains(wrap)) {
            throw new RuntimeException("溢出方式不支持：" + wrap);
        }
        String format = variant.getString("format");
        if (format != null && !PANEL_FORMATS.contains(format)) {
            throw new RuntimeException("数值格式不支持：" + format);
        }
        String emptyText = variant.getString("emptyText");
        if (emptyText != null && emptyText.length() > EMPTY_TEXT_MAX) {
            throw new RuntimeException("空值占位过长，最多 " + EMPTY_TEXT_MAX + " 字符：" + emptyText.length());
        }
        validateStyle(variant.getJSONObject("style"));
    }

    /**
     * 校验控件参数：多余键拒绝，数值越界报出具体键名，不做静默裁剪。
     */
    private void validateControlProps(String control, JSONObject props) {
        if (props == null) {
            return;
        }
        Set<String> allowed = CONTROL_PROP_KEYS.getOrDefault(control, new HashSet<>());
        for (String key : props.keySet()) {
            if (!allowed.contains(key)) {
                throw new RuntimeException("控件参数不支持：" + key);
            }
        }
        if ("tag".equals(control)) {
            String tone = props.getString("tone");
            if (tone != null && !tone.isEmpty() && !TAG_TONES.contains(tone)) {
                throw new RuntimeException("状态标签色调不支持：" + tone);
            }
            validateTagMap(props.getString("tagMap"));
            requireBoolean(props, "dot");
            requireBoolean(props, "outline");
        }
        if ("progress".equals(control)) {
            Object max = props.get("max");
            if (max != null) {
                Number number = props.getDouble("max");
                if (number == null || number.doubleValue() <= 0) {
                    throw new RuntimeException("进度条分母必须是正数：max=" + max);
                }
            }
        }
        if ("avatar".equals(control)) {
            requireRange(props, "size", 14, 40);
            requireRange(props, "bgAlpha", 0, 100);
            requireBoolean(props, "avatarOnly");
            String bg = props.getString("bg");
            if (bg != null && !bg.isEmpty() && !bg.matches("^#[0-9a-fA-F]{6}$")) {
                throw new RuntimeException("颜色写法不支持：bg=" + bg);
            }
            String shape = props.getString("shape");
            if (shape != null && !shape.isEmpty() && !Set.of("circle", "square").contains(shape)) {
                throw new RuntimeException("头像形状不支持：shape=" + shape);
            }
            String fill = props.getString("fill");
            if (fill != null && !fill.isEmpty() && !Set.of("tinted", "solid").contains(fill)) {
                throw new RuntimeException("头像填充不支持：fill=" + fill);
            }
            String extract = props.getString("extract");
            if (extract != null && !extract.isEmpty()
                    && !Set.of("first", "last2", "company", "last").contains(extract)) {
                throw new RuntimeException("取字规则不支持：extract=" + extract);
            }
            for (String key : new String[]{"coreField", "imageField"}) {
                String value = props.getString(key);
                if (value != null && value.length() > FIELD_NAME_MAX) {
                    throw new RuntimeException("字段名过长，最多 " + FIELD_NAME_MAX + " 字符：" + key + "=" + value.length());
                }
            }
        }
        if ("link".equals(control)) {
            String href = props.getString("hrefTemplate");
            if (href != null && href.length() > HREF_TEMPLATE_MAX) {
                throw new RuntimeException("跳转模板过长，最多 " + HREF_TEMPLATE_MAX + " 字符：hrefTemplate=" + href.length());
            }
            String target = props.getString("target");
            if (target != null && !target.isEmpty() && !"_blank".equals(target) && !"_self".equals(target)) {
                throw new RuntimeException("跳转方式不支持：target=" + target);
            }
        }
        if ("image".equals(control)) {
            requireRange(props, "width", 10, 80);
            requireRange(props, "height", 10, 80);
        }
    }

    /**
     * 数值类参数的范围校验，越界时报出键名与当前值。
     */
    private void requireRange(JSONObject props, String key, int min, int max) {
        if (!props.containsKey(key) || props.get(key) == null) {
            return;
        }
        Number number = props.getDouble(key);
        if (number == null || number.doubleValue() < min || number.doubleValue() > max) {
            throw new RuntimeException("控件参数越界：" + key + " 必须在 " + min + " 到 " + max + " 之间，当前 " + props.get(key));
        }
    }

    /**
     * 开关类参数的类型校验：只接受 true 与 false，别把字符串写进 JSON。
     */
    private void requireBoolean(JSONObject props, String key) {
        if (!props.containsKey(key) || props.get(key) == null) {
            return;
        }
        Object value = props.get(key);
        if (!(value instanceof Boolean)) {
            throw new RuntimeException("控件参数类型错误：" + key + " 必须是 true 或 false，当前 " + value);
        }
    }

    /**
     * 状态映射逐行校验「值=颜色」，颜色只认 6 位 #rrggbb。
     */
    private void validateTagMap(String tagMap) {
        if (tagMap == null || tagMap.isEmpty()) {
            return;
        }
        if (tagMap.length() > TAG_MAP_MAX) {
            throw new RuntimeException("状态映射过长，最多 " + TAG_MAP_MAX + " 字符：tagMap=" + tagMap.length());
        }
        for (String line : tagMap.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int split = trimmed.lastIndexOf('=');
            if (split <= 0 || split == trimmed.length() - 1) {
                throw new RuntimeException("状态映射每行要写成「值=颜色」：tagMap=" + trimmed);
            }
            String color = trimmed.substring(split + 1).trim();
            if (!COLOR_PATTERN.matcher(color).matches()) {
                throw new RuntimeException("状态颜色写法不支持：" + color);
            }
        }
    }

    /**
     * 校验条件：连接方式、条数上限、左右值来源、比较方式与计算列引用。
     */
    private void validateCond(JSONObject cond, Set<String> calcNames) {
        if (cond == null) {
            return;
        }
        String mode = cond.getString("mode");
        if (mode != null && !LOGIC_MODES.contains(mode)) {
            throw new RuntimeException("条件组的连接方式不支持：" + mode);
        }
        JSONArray items = cond.getJSONArray("items");
        if (items == null) {
            return;
        }
        if (items.size() > COND_ITEMS_MAX) {
            throw new RuntimeException("条件个数超过 " + COND_ITEMS_MAX + " 个：" + items.size());
        }
        for (int i = 0; i < items.size(); i++) {
            JSONObject item = items.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String op = item.getString("op");
            if (op == null || !CONDITION_OPS.contains(op)) {
                throw new RuntimeException("条件里的比较方式不支持：" + op);
            }
            validateCondSide(item, "lk", "left", calcNames);
            // empty / notempty 只看左值，右值允许缺省；其余比较必须给出右值来源
            if (!"empty".equals(op) && !"notempty".equals(op)) {
                validateCondSide(item, "rk", "right", calcNames);
            }
        }
    }

    /**
     * 校验条件一侧：来源必填且在三选之内，取值非空，来源是计算列时必须命中 calcs 名称。
     */
    private void validateCondSide(JSONObject item, String sourceKey, String valueKey, Set<String> calcNames) {
        String label = "lk".equals(sourceKey) ? "左值" : "右值";
        String source = item.getString(sourceKey);
        if (source == null || !CONDITION_SOURCES.contains(source)) {
            throw new RuntimeException(label + "来源不支持：" + sourceKey + "=" + source);
        }
        String value = item.getString(valueKey);
        if (value == null || value.trim().isEmpty()) {
            throw new RuntimeException(label + "不能为空：" + valueKey);
        }
        if ("calc".equals(source) && !calcNames.contains(value.trim())) {
            throw new RuntimeException(label + "引用了不存在的计算列：" + value);
        }
    }

    /**
     * 校验样式对象：键必须落在样式白名单内，颜色只认 6 位 #rrggbb，数值越界报键名；
     * 边框线型只认三种，四边开关只认布尔，空串与 null 表示这一项没设。
     */
    private void validateStyle(JSONObject style) {
        validateStyle(style, STYLE_KEYS);
    }

    /**
     * 校验列级外观：键只认外观相关项，其余规则与格子样式一致。
     */
    private void validateColumnStyle(JSONObject style) {
        validateStyle(style, COLUMN_STYLE_KEYS);
    }

    /**
     * 校验样式对象，白名单由调用方给出。
     */
    private void validateStyle(JSONObject style, Set<String> allowedKeys) {
        if (style == null) {
            return;
        }
        for (String key : style.keySet()) {
            if (!allowedKeys.contains(key)) {
                throw new RuntimeException("样式字段不支持：" + key);
            }
        }
        for (String key : STYLE_COLOR_KEYS) {
            String value = style.getString(key);
            if (value != null && !value.isEmpty() && !COLOR_PATTERN.matcher(value).matches()) {
                throw new RuntimeException("颜色写法不支持：" + value);
            }
        }
        requireStyleRange(style, "size", 10, 24);
        requireStyleRange(style, "borderWidth", 0, 4);
        requireStyleRange(style, "radius", 0, 20);
        requireStyleRange(style, "padding", 0, 40);
        requireStyleRange(style, "paddingX", 0, 40);
        requireStyleRange(style, "paddingY", 0, 40);
        requireStyleRange(style, "gap", 0, 40);
        // 内容间距的上下分量，作用于折行时的行间
        requireStyleRange(style, "gapY", 0, 40);
        // 文字背景色的内边距与圆角，上限与前端输入框一致
        requireStyleRange(style, "textPadX", 0, 40);
        requireStyleRange(style, "textPadY", 0, 20);
        requireStyleRange(style, "textRadius", 0, 20);
        requireStyleRange(style, "iconSize", 12, 32);
        String borderStyle = style.getString("borderStyle");
        if (borderStyle != null && !borderStyle.isEmpty() && !BORDER_STYLES.contains(borderStyle)) {
            throw new RuntimeException("线型不支持：" + borderStyle);
        }
        for (String key : BORDER_SIDE_KEYS) {
            Object value = style.get(key);
            if (value != null && !(value instanceof Boolean)) {
                throw new RuntimeException("边框四边取值必须是 true 或 false：" + key);
            }
        }
        Object dot = style.get("dot");
        if (dot != null && !(dot instanceof Boolean)) {
            throw new RuntimeException("色点开关取值必须是 true 或 false：dot");
        }
    }

    /**
     * 样式里的数值项范围校验，越界时报出键名。
     */
    private void requireStyleRange(JSONObject style, String key, int min, int max) {
        if (!style.containsKey(key) || style.get(key) == null) {
            return;
        }
        Number number = style.getDouble(key);
        if (number == null || number.doubleValue() < min || number.doubleValue() > max) {
            throw new RuntimeException("样式取值越界：" + key + " 必须在 " + min + " 到 " + max + " 之间，当前 " + style.get(key));
        }
    }

    /**
     * 校验排序设置：字段名只放行字母数字与下划线，排序方向只认升降。
     */
    private void validateSort(JSONObject sort) {
        if (sort == null) {
            return;
        }
        String field = sort.getString("field");
        String direction = sort.getString("order");
        if (direction == null || direction.isEmpty()) {
            direction = sort.getString("direction");
        }
        if (field != null && !field.isEmpty() && !field.matches("^[A-Za-z0-9_]+$")) {
            throw new RuntimeException("排序字段写法不支持：" + field);
        }
        if (direction != null && !direction.isEmpty()
                && !"asc".equals(direction) && !"desc".equals(direction)) {
            throw new RuntimeException("排序方向不支持：" + direction);
        }
    }

    /**
     * 写列行：整份替换，保存与重置都走这里。
     */
    private void writeColumns(SaveContext ctx) {
        writeColumns(ctx, null);
    }

    /**
     * 写列行，重置时带上删之前的固定位置，按列名认领回去。
     *
     * @param ctx - 保存上下文
     * @param oldFixedSetting - 重置时保留的固定位置与系统列标记，保存时传 null
     */
    private void writeColumns(SaveContext ctx, Map<String, STableColumnConfigVo> oldFixedSetting) {
        deleteUserConfigData(ctx.getPageCode(), ctx.getStaffId());
        insertAllConfigData(ctx, oldFixedSetting);
    }

    /**
     * 写编排：先差异写存在的列，再清掉本页已不存在的编排行。
     */
    private void writePanels(SaveContext ctx) {
        boolean defaultColumns = SYSTEM_DEFAULT_STAFF_ID.equals(ctx.getStaffId());
        if (defaultColumns) {
            renderService.savePanels(ctx.getStaffId(), ctx.getTableCode(), ctx.getPanelByName(), ctx.getPanelDbversionByName());
        } else {
            renderService.savePanels(ctx.getTableCode(), ctx.getPanelByName(), ctx.getPanelDbversionByName());
        }
        // 系统列漏传时不会带编排，但它的编排还在库里、列也还在，清无用编排时不能把它算成多余的
        List<String> keep = new ArrayList<>(ctx.getPanelByName().keySet());
        for (STableColumnConfigVo row : ctx.getList()) {
            if (Boolean.TRUE.equals(row.getIs_system()) && !keep.contains(row.getName())) {
                keep.add(row.getName());
            }
        }
        if (defaultColumns) {
            renderService.removeUnused(ctx.getStaffId(), ctx.getTableCode(), keep);
        } else {
            renderService.removeUnused(ctx.getTableCode(), keep);
        }
    }

    /**
     * 插入整份列配置，顺序按数组先后，pin 为固定位置，fix 为系统列标记。
     *
     * @param ctx - 保存上下文，列树与表格编码都在里面
     * @param oldFixedSetting - 重置时保留的固定位置，保存时传 null
     */
    private void insertAllConfigData(SaveContext ctx, Map<String, STableColumnConfigVo> oldFixedSetting) {
        List<STableColumnConfigVo> list = ctx.getList();
        for (int i = 0; i < list.size(); i++) {
            STableColumnConfigVo vo = list.get(i);
            STableColumnConfigVo oldSetting = oldFixedSetting == null ? null : oldFixedSetting.get(vo.getName());

            boolean system = Boolean.TRUE.equals(vo.getIs_system());

            STableColumnConfigEntity mainEntity = new STableColumnConfigEntity();
            mainEntity.setName(vo.getName());
            mainEntity.setLabel(vo.getLabel());
            // 系统列按自己原来的顺序落位，其余列按数组先后；补插的系统列不能因为排在数组末尾就跑到最后
            mainEntity.setSort(system && vo.getSort() != null ? vo.getSort() : i);
            mainEntity.setSort_dir(vo.getSort_dir());
            mainEntity.setTable_code(ctx.getTableCode());
            mainEntity.setTable_id(ctx.getTableId());
            mainEntity.setStaff_id(ctx.getStaffId());
            mainEntity.setIs_group(vo.getIs_group());
            mainEntity.setColumn_type(normalizeColumnType(vo.getColumn_type(), vo.getIs_group()));
            mainEntity.setIs_system(system);
            if (oldFixedSetting == null) {
                mainEntity.setFix(vo.getFix());
                mainEntity.setPin(vo.getPin());
                mainEntity.setIs_enable(vo.getIs_enable() != null ? vo.getIs_enable() : true);
                mainEntity.setIs_delete(vo.getIs_delete() != null ? vo.getIs_delete() : false);
            } else {
                // 重置后所有列都显示，固定位置按列名认领回来
                mainEntity.setFix(oldSetting != null && Boolean.TRUE.equals(oldSetting.getFix()));
                mainEntity.setPin(oldSetting != null ? oldSetting.getPin() : null);
                // 重置后模板列全部显示；系统列保留使用者自己设的显示与隐藏
                mainEntity.setIs_enable(system && vo.getIs_enable() != null ? vo.getIs_enable() : true);
                mainEntity.setIs_delete(false);
            }

            mapper.insert(mainEntity);

            if (vo.getIs_group() != null && vo.getIs_group() == 1
                    && vo.getGroupChildren() != null && !vo.getGroupChildren().isEmpty()) {
                insertGroupChildrenData(vo.getGroupChildren(), mainEntity.getId(), ctx);
            }
        }
    }

    /**
     * 插入分组子列，顺序按数组先后。
     */
    private void insertGroupChildrenData(List<STableColumnConfigVo> children, Integer parentId, SaveContext ctx) {
        for (int i = 0; i < children.size(); i++) {
            STableColumnConfigVo childVo = children.get(i);

            STableColumnConfigDetailEntity childEntity = new STableColumnConfigDetailEntity();
            childEntity.setConfig_id(parentId);
            childEntity.setTable_code(ctx.getTableCode());
            childEntity.setTable_id(ctx.getTableId());
            childEntity.setName(childVo.getName());
            childEntity.setLabel(childVo.getLabel());
            childEntity.setSort(i);
            childEntity.setColumn_type(normalizeColumnType(childVo.getColumn_type(), null));
            childEntity.setIs_enable(childVo.getIs_enable() != null ? childVo.getIs_enable() : true);
            childEntity.setIs_delete(childVo.getIs_delete() != null ? childVo.getIs_delete() : false);
            detailMapper.insert(childEntity);
        }
    }

    /**
     * 拼一个只带页面标识的查询条件，读回列配置时用。
     */
    private STableColumnConfigVo pageCodeVo(String pageCode) {
        STableColumnConfigVo query = new STableColumnConfigVo();
        query.setPage_code(pageCode);
        return query;
    }

    /**
     * 保存与重置共用的中间结果。
     */
    private static class SaveContext {

        /**
         * 页面标识
         */
        private String pageCode;

        /**
         * 表格编码，编排表按它关联
         */
        private String tableCode;

        /**
         * 表格主键
         */
        private Integer tableId;

        /**
         * 当前员工ID，本次写入的列行都归到这个人名下
         */
        private Long staffId;

        /**
         * 已归一列性质、已补列名的列树
         */
        private List<STableColumnConfigVo> list;

        /**
         * 列名到旧列行的映射，写入前读库留底，用来认领系统列标记
         */
        private final Map<String, STableColumnConfigVo> oldByName = new HashMap<>();

        /**
         * 列名到编排 JSON 的映射，只含自定义列
         */
        private final Map<String, String> panelByName = new HashMap<>();

        /**
         * 列名到前端带回的编排版本号的映射；没有版本的列在写入时按库里现值判断
         */
        private final Map<String, Integer> panelDbversionByName = new HashMap<>();

        /**
         * 新增列的临时标识到最终列名的映射
         */
        private final List<STableColumnCreatedMappingVo> createdMappings = new ArrayList<>();

        public String getPageCode() {
            return pageCode;
        }

        public void setPageCode(String pageCode) {
            this.pageCode = pageCode;
        }

        public String getTableCode() {
            return tableCode;
        }

        public void setTableCode(String tableCode) {
            this.tableCode = tableCode;
        }

        public Integer getTableId() {
            return tableId;
        }

        public void setTableId(Integer tableId) {
            this.tableId = tableId;
        }

        public Long getStaffId() {
            return staffId;
        }

        public void setStaffId(Long staffId) {
            this.staffId = staffId;
        }

        public List<STableColumnConfigVo> getList() {
            return list;
        }

        public void setList(List<STableColumnConfigVo> list) {
            this.list = list;
        }

        public Map<String, STableColumnConfigVo> getOldByName() {
            return oldByName;
        }

        public Map<String, String> getPanelByName() {
            return panelByName;
        }

        public Map<String, Integer> getPanelDbversionByName() {
            return panelDbversionByName;
        }

        public List<STableColumnCreatedMappingVo> getCreatedMappings() {
            return createdMappings;
        }
    }

    /**
     * 取登录态里的员工ID。
     *
     * <p>列设置按人隔离，取不到员工身份就没有可读写的范围，直接中断本次操作。
     *
     * @returns 当前登录员工的员工ID
     */
    private Long currentStaffId() {
        Long staffId = SecurityUtil.getStaff_id();
        if (staffId == null) {
            throw new RuntimeException("未取到当前员工身份，请重新登录后再试");
        }
        return staffId;
    }
}
