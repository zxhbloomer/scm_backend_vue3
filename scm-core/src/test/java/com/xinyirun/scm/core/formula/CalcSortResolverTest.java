package com.xinyirun.scm.core.formula;

import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigMapper;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * 计算列排序的公共编译组件。
 *
 * <p>只验证编译与兜底：能不能按人取到列编排、公式能不能下推、方向怎么归一、出问题的场景一律返回 null
 * 让调用方退回普通排序。不起 Spring 容器，mapper 与登录态都换成替身。
 */
class CalcSortResolverTest {

    private static final Long STAFF_ID = 9L;

    /** 字典类型维护页 */
    private static final String DICT_PAGE_CODE = "P00000035";

    /** 企业登记页，多菜单共用同一个页面编码 */
    private static final String ENTERPRISE_PAGE_CODE = "P00000160";

    private static CalcSortResolver resolverWith(STableColumnConfigMapper mapper) {
        return new CalcSortResolver(mapper);
    }

    private static STableColumnConfigVo columnRow(String name, String panelJson) {
        STableColumnConfigVo row = new STableColumnConfigVo();
        row.setName(name);
        row.setPanel_json(panelJson);
        return row;
    }

    private static String panel(String... nameExpressionPairs) {
        StringBuilder builder = new StringBuilder("{\"calcs\":[");
        for (int index = 0; index < nameExpressionPairs.length; index += 2) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append("{\"name\":\"").append(nameExpressionPairs[index])
                .append("\",\"expression\":\"").append(nameExpressionPairs[index + 1])
                .append("\",\"format\":\"number\"}");
        }
        return builder.append("]}").toString();
    }

    @Test
    void compilesCalcColumnWithGivenAlias() {
        STableColumnConfigMapper mapper = mock(STableColumnConfigMapper.class);
        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(mapper.listWithDetails(any(), eq(STAFF_ID)))
                .thenReturn(List.of(columnRow("gross", panel("gross", "[amount] * 1.13"))));

            String sql = resolverWith(mapper).resolve(ENTERPRISE_PAGE_CODE, "gross", "gross:desc", "t1");

            assertEquals("t1.amount * 1.13 desc, t1.id", sql,
                "计算列要按主表别名编译，末尾补主键保证翻页稳定");
        }
    }

    @Test
    void usesSameAliasAsCallerForDictPage() {
        STableColumnConfigMapper mapper = mock(STableColumnConfigMapper.class);
        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(mapper.listWithDetails(any(), eq(STAFF_ID)))
                .thenReturn(List.of(columnRow("gross", panel("gross", "[amount] * 2"))));

            String sql = resolverWith(mapper).resolve(DICT_PAGE_CODE, "gross", "gross:asc", "t");

            assertEquals("t.amount * 2 asc, t.id", sql);
        }
    }

    @Test
    void unknownDirectionFallsBackToAsc() {
        STableColumnConfigMapper mapper = mock(STableColumnConfigMapper.class);
        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(mapper.listWithDetails(any(), eq(STAFF_ID)))
                .thenReturn(List.of(columnRow("gross", panel("gross", "[amount] * 2"))));

            assertNull(resolverWith(mapper).resolve(DICT_PAGE_CODE, "gross", "gross", "t"));
            assertEquals("t.amount * 2 asc, t.id",
                resolverWith(mapper).resolve(DICT_PAGE_CODE, "gross", "gross:downward", "t"),
                "方向只认 desc，其余一律按升序，不把参数原样拼进 SQL");
        }
    }

    @Test
    void circularCalcReturnsNull() {
        STableColumnConfigMapper mapper = mock(STableColumnConfigMapper.class);
        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(mapper.listWithDetails(any(), eq(STAFF_ID)))
                .thenReturn(List.of(columnRow("gross", panel("gross", "[net] * 2", "net", "[gross] * 2"))));

            assertNull(resolverWith(mapper).resolve(DICT_PAGE_CODE, "gross", "gross:desc", "t"),
                "计算列互相引用编不出 SQL，列表退回普通排序");
        }
    }

    @Test
    void uncompilableExpressionReturnsNull() {
        STableColumnConfigMapper mapper = mock(STableColumnConfigMapper.class);
        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(mapper.listWithDetails(any(), eq(STAFF_ID)))
                .thenReturn(List.of(columnRow("tax", panel("tax", "[含税金额] + 1"))));

            assertNull(resolverWith(mapper).resolve(DICT_PAGE_CODE, "tax", "tax:desc", "t"),
                "中文列名映射不成物理列，编译返回 null");
        }
    }

    @Test
    void missingStaffOrColumnReturnsNull() {
        STableColumnConfigMapper mapper = mock(STableColumnConfigMapper.class);
        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(null);
            assertNull(resolverWith(mapper).resolve(DICT_PAGE_CODE, "gross", "gross:desc", "t"));
        }
        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(mapper.listWithDetails(any(), eq(STAFF_ID)))
                .thenReturn(List.of(columnRow("other", panel("other", "[amount] * 2"))));

            assertNull(resolverWith(mapper).resolve(DICT_PAGE_CODE, "gross", "gross:desc", "t"),
                "本页没有这一列的编排时不排序");
            assertNull(resolverWith(mapper).resolve(DICT_PAGE_CODE, "other", "gross:desc", "t"),
                "编排里没有同名的计算列时不排序");
            assertNull(resolverWith(mapper).resolve(DICT_PAGE_CODE, null, "gross:desc", "t"));
            assertNull(resolverWith(mapper).resolve(null, "gross", "gross:desc", "t"));
        }
    }
}
