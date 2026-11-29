package com.xinyirun.scm.core.formula;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigMapper;
import com.xinyirun.scm.common.utils.formula.CalcDef;
import com.xinyirun.scm.common.utils.formula.FormulaEvaluator;
import com.xinyirun.scm.common.utils.formula.FormulaSqlCompiler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 把列表页传来的「自定义列名:方向」编译成可以直接拼进 order by 的排序内容。
 *
 * <p>自定义列（计算列）不是库里的物理列，没法走分页插件的字段排序，只能把生成它的公式
 * 下推成 SQL 表达式再排序。编译要用到该列在当前页面、当前员工名下的列编排，所以按页面编码
 * 取配置：页面标识统一用 {@code s_table_config.page_code}，与列设置写入时一致。
 *
 * <p>任何一步不成立都返回 null（调用方退回普通排序或不排序），列表不能因为一个公式编不过就整页报错。
 */
@Slf4j
@Component
public class CalcSortResolver {

    /**
     * 计算列排序编译结果的字符白名单：只允许列名、数字、括号、比较与四则运算、逗号、空格和字符串字面量。
     *
     * <p>这是落进 SQL 前的最后一道检查，与 {@link FormulaSqlCompiler} 内部的 token 白名单互为冗余。
     */
    private static final Pattern CALC_SORT_SQL = Pattern.compile("^[A-Za-z0-9_.() ,<>!=*+'%/-]+$");

    private final STableColumnConfigMapper tableColumnConfigMapper;

    public CalcSortResolver(STableColumnConfigMapper tableColumnConfigMapper) {
        this.tableColumnConfigMapper = tableColumnConfigMapper;
    }

    /**
     * 编译计算列排序。
     *
     * @param pageCode   列表页在 {@code s_pages} 里的编码，列配置按它关联
     * @param calcColumn 自定义列的 column_name，用来定位这一列的编排
     * @param calcSort   前端传来的「计算列名:方向」，方向只认 desc，其余按升序
     * @param tableAlias 本次查询主表的别名，编译出的字段和兜底 id 都挂在这个别名下
     * @returns 形如 {@code (t1.amount * 1.13) desc, t1.id} 的排序内容；不排序时返回 null
     */
    public String resolve(String pageCode, String calcColumn, String calcSort, String tableAlias) {
        if (pageCode == null || pageCode.isBlank()
            || calcSort == null || calcSort.isBlank()
            || calcColumn == null || calcColumn.isBlank()
            || tableAlias == null || tableAlias.isBlank()) {
            return null;
        }
        int split = calcSort.lastIndexOf(':');
        if (split <= 0 || split == calcSort.length() - 1) {
            log.warn("计算列排序参数格式不正确，本次不按计算列排序：{}", calcSort);
            return null;
        }
        String calcName = calcSort.substring(0, split).trim();
        String direction = calcSort.substring(split + 1).trim().toLowerCase(Locale.ROOT);
        // 方向只认 desc，其余（含 asc 与任何乱写的内容）一律按升序，不把参数原样拼进去
        String order = "desc".equals(direction) ? "desc" : "asc";
        Map<String, CalcDef> calcs = readCalcDefs(pageCode, calcColumn.trim());
        if (calcs == null || calcs.isEmpty()) {
            return null;
        }
        CalcDef target = calcs.get(calcName);
        if (target == null) {
            log.warn("列「{}」里没有名为「{}」的计算列，本次不按计算列排序", calcColumn, calcName);
            return null;
        }
        String sql = FormulaSqlCompiler.toSql(target.getExpression(), calcs, name -> tableAlias + "." + name);
        if (sql == null) {
            log.warn("计算列「{}」的公式不能下推成 SQL，本次按默认顺序返回", calcName);
            return null;
        }
        // 末尾固定补主键：同值时翻页不重复不丢行
        String sortSql = sql + " " + order + ", " + tableAlias + ".id";
        if (!CALC_SORT_SQL.matcher(sortSql).matches()) {
            log.warn("计算列排序编译结果未通过字符白名单，本次按默认顺序返回：{}", sortSql);
            return null;
        }
        return sortSql;
    }

    /**
     * 取出该列编排里的计算列定义，按名称索引。
     *
     * <p>panel_json 只在 listWithDetails 里 join 出来，selectByTableCode 拿不到，所以走前者；
     * 配置按人保存，取不到当前员工或该员工没配过这一列时返回 null。
     */
    private Map<String, CalcDef> readCalcDefs(String pageCode, String columnName) {
        Long staffId = SecurityUtil.getStaff_id();
        if (staffId == null) {
            log.warn("没有取到当前员工身份，本次不按计算列排序");
            return null;
        }
        STableColumnConfigVo query = new STableColumnConfigVo();
        query.setPage_code(pageCode);
        List<STableColumnConfigVo> rows = tableColumnConfigMapper.listWithDetails(query, staffId);
        for (STableColumnConfigVo row : rows) {
            if (row == null || !columnName.equals(row.getName())) {
                continue;
            }
            return parseCalcs(row.getPanel_json());
        }
        log.warn("没有找到列「{}」的编排，本次不按计算列排序", columnName);
        return null;
    }

    /** 从编排 JSON 里取 calcs；结构不对就当没有，不去猜 */
    private Map<String, CalcDef> parseCalcs(String panelJson) {
        if (panelJson == null || panelJson.isBlank()) {
            return Map.of();
        }
        JSONObject panel;
        try {
            panel = JSON.parseObject(panelJson);
        } catch (RuntimeException ex) {
            log.warn("列编排的 JSON 解析失败，本次不按计算列排序", ex);
            return null;
        }
        JSONArray array = panel == null ? null : panel.getJSONArray("calcs");
        if (array == null || array.isEmpty()) {
            return Map.of();
        }
        Map<String, CalcDef> calcs = new LinkedHashMap<>();
        for (int index = 0; index < array.size(); index++) {
            JSONObject item = array.getJSONObject(index);
            if (item == null) {
                continue;
            }
            String name = item.getString("name");
            String expression = item.getString("expression");
            if (name == null || name.isBlank() || expression == null || expression.isBlank()) {
                continue;
            }
            calcs.put(name, new CalcDef(name, expression, item.getString("format")));
        }
        return calcs;
    }
}
