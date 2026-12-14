package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.entity.sys.table.STableColumnConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnRenderVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.pages.SPagesMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigDetailMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnRenderMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableConfigMapper;
import com.xinyirun.scm.core.system.service.sys.table.ISTableColumnRenderService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 列设置的出参与保存冲突。
 *
 * <p>只验证两件事：读出来的编排带着 dbversion 一起出参，保存时用前端带回的版本做条件更新，
 * 版本对不上就报冲突。不起 Spring 容器，mapper 与登录态都换成替身。
 */
class STableColumnConfigServiceImplTest {

    /** 起内嵌容器没必要，这里按真实登录员工取值 */
    private static final Long STAFF_ID = 9L;

    @Test
    void listCarriesRenderDbversion() throws Exception {
        STableColumnConfigMapper configMapper = mock(STableColumnConfigMapper.class);
        STableColumnConfigServiceImpl service = new STableColumnConfigServiceImpl();
        inject(service, "mapper", configMapper);

        STableColumnConfigVo row = new STableColumnConfigVo();
        row.setId(11);
        row.setName("amount");
        row.setIs_group(0);
        row.setPanel_json("{\"kind\":\"layout\",\"cells\":");
        row.setDbversion(7);

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(configMapper.listWithDetails(any(), eq(STAFF_ID))).thenReturn(List.of(row));

            List<STableColumnConfigVo> result = service.list(new STableColumnConfigVo());

            assertEquals(1, result.size());
            assertEquals(Integer.valueOf(7), result.get(0).getRender().getDbversion(),
                "出参要带上库里读出的编排版本，前端保存时要原样带回");
        }
    }

    @Test
    void listKeepsRenderNullWhenNoPanel() throws Exception {
        STableColumnConfigMapper configMapper = mock(STableColumnConfigMapper.class);
        STableColumnConfigServiceImpl service = new STableColumnConfigServiceImpl();
        inject(service, "mapper", configMapper);

        STableColumnConfigVo row = new STableColumnConfigVo();
        row.setId(12);
        row.setName("remark");
        row.setIs_group(0);

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(configMapper.listWithDetails(any(), eq(STAFF_ID))).thenReturn(List.of(row));

            List<STableColumnConfigVo> result = service.list(new STableColumnConfigVo());

            assertEquals(1, result.size());
            // 模板列没有编排，出参不能多出一个只有版本号的空对象
            assertEquals(null, result.get(0).getRender());
        }
    }

    @Test
    void savePanelsThrowsWhenDbversionStale() throws Exception {
        STableColumnRenderMapper renderMapper = mock(STableColumnRenderMapper.class);
        STableColumnRenderServiceImpl service = new STableColumnRenderServiceImpl();
        inject(service, "mapper", renderMapper);

        STableColumnRenderVo current = new STableColumnRenderVo();
        current.setColumn_name("c1");
        current.setDbversion(3);
        when(renderMapper.selectByTableCode("t_demo", STAFF_ID)).thenReturn(List.of(current));
        // 前端带回的是 2，库里已经是 3，条件更新影响 0 行
        when(renderMapper.updatePanel("t_demo", "c1", "{}", 2, STAFF_ID)).thenReturn(0);

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.savePanels("t_demo", Map.of("c1", "{}"), Map.of("c1", 2)));

            assertEquals("列配置已被他人修改，请刷新页面后重试", error.getMessage());
        }
    }

    @Test
    void savePanelsUsesClientDbversion() throws Exception {
        STableColumnRenderMapper renderMapper = mock(STableColumnRenderMapper.class);
        STableColumnRenderServiceImpl service = new STableColumnRenderServiceImpl();
        inject(service, "mapper", renderMapper);

        STableColumnRenderVo current = new STableColumnRenderVo();
        current.setColumn_name("c1");
        current.setDbversion(3);
        when(renderMapper.selectByTableCode("t_demo", STAFF_ID)).thenReturn(List.of(current));
        when(renderMapper.updatePanel("t_demo", "c1", "{}", 3, STAFF_ID)).thenReturn(1);

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            // 没带版本的列退回库里现值，写入照旧成功
            service.savePanels("t_demo", Map.of("c1", "{}"), null);

            verify(renderMapper).updatePanel("t_demo", "c1", "{}", 3, STAFF_ID);
        }
    }

    @Test
    void listReportsLegacyPanelAndHidesIt() throws Exception {
        STableColumnConfigMapper configMapper = mock(STableColumnConfigMapper.class);
        STableColumnConfigServiceImpl service = new STableColumnConfigServiceImpl();
        inject(service, "mapper", configMapper);

        // 清理脚本没执行时库里的旧结构：带 version 与 canvas，没有 cells
        String legacy = "{\"version\":2,\"canvas\":{\"rows\":[]},\"rules\":[{\"field\":\"a\"}]}";
        STableColumnConfigVo row = new STableColumnConfigVo();
        row.setId(13);
        row.setName("amount");
        row.setIs_group(0);
        row.setPanel_json(legacy);
        row.setDbversion(4);

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(configMapper.listWithDetails(any(), eq(STAFF_ID))).thenReturn(List.of(row));

            List<STableColumnConfigVo> result = service.list(new STableColumnConfigVo());

            STableColumnRenderVo render = result.get(0).getRender();
            assertEquals(null, render.getPanel(), "旧结构不能原样下发给前端，否则渲染成空白且没有任何提示");
            assertEquals("该列配置来自旧结构，请删除后重新配置", render.getReadError());
            assertEquals(legacy, render.getRawPanel());
            assertEquals(Integer.valueOf(4), render.getDbversion());
        }
    }

    @Test
    void listKeepsParseFailureMessageForBrokenPanel() throws Exception {
        STableColumnConfigMapper configMapper = mock(STableColumnConfigMapper.class);
        STableColumnConfigServiceImpl service = new STableColumnConfigServiceImpl();
        inject(service, "mapper", configMapper);

        STableColumnConfigVo row = new STableColumnConfigVo();
        row.setId(14);
        row.setName("amount");
        row.setIs_group(0);
        row.setPanel_json("{\"kind\":\"layout\",\"cells\":" + "{");

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(configMapper.listWithDetails(any(), eq(STAFF_ID))).thenReturn(List.of(row));

            STableColumnRenderVo render = service.list(new STableColumnConfigVo()).get(0).getRender();

            assertEquals(null, render.getPanel());
            assertEquals("该列配置无法解析", render.getReadError(),
                "JSON 都解析不了属于结构损坏，与旧结构区分开");
        }
    }

    @Test
    void listParsesNewStructurePanel() throws Exception {
        STableColumnConfigMapper configMapper = mock(STableColumnConfigMapper.class);
        STableColumnConfigServiceImpl service = new STableColumnConfigServiceImpl();
        inject(service, "mapper", configMapper);

        String current = "{\"kind\":\"layout\",\"rows\":1,\"widths\":[100],\"cells\":[{\"t\":\"a\"}],\"calcs\":[],\"sort\":[]}";
        STableColumnConfigVo row = new STableColumnConfigVo();
        row.setId(15);
        row.setName("amount");
        row.setIs_group(0);
        row.setPanel_json(current);

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(configMapper.listWithDetails(any(), eq(STAFF_ID))).thenReturn(List.of(row));

            STableColumnRenderVo render = service.list(new STableColumnConfigVo()).get(0).getRender();

            assertEquals(true, render.getPanel() != null, "新结构照常下发");
            assertEquals(null, render.getReadError());
        }
    }

    @Test
    void saveBackfillsMissingSystemColumns() throws Exception {
        Fixture f = Fixture.create();
        List<STableColumnConfigVo> submitted = f.templateNodes();
        submitted.forEach(node -> node.setPage_code(f.pageCode));

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            f.service.saveListAndReturn(submitted);

            List<STableColumnConfigEntity> written = f.capturedInserts(15);
            long systemCount = written.stream().filter(row -> Boolean.TRUE.equals(row.getIs_system())).count();
            assertEquals(15, written.size(), "漏传的系统列要补插，写入应是 11 模板 + 4 系统列");
            assertEquals(4L, systemCount, "四行系统列都要带着 is_system = 1 落库");
        }
    }

    @Test
    void backfilledSystemColumnKeepsSortAndEnable() throws Exception {
        Fixture f = Fixture.create();
        List<STableColumnConfigVo> submitted = f.templateNodes();
        submitted.forEach(node -> node.setPage_code(f.pageCode));

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            f.service.saveListAndReturn(submitted);

            STableColumnConfigEntity backfilled = f.capturedInserts(15).stream()
                .filter(row -> "custom_bd00f08e6e6b4b9c85b962fe5b359a51".equals(row.getName()))
                .findFirst().orElseThrow();
            assertEquals(Integer.valueOf(7), backfilled.getSort(), "系统列按自己原来的顺序落位");
            assertEquals(Boolean.FALSE, backfilled.getIs_enable(), "使用者把系统列设成不显示，补插时要沿用");
        }
    }

    @Test
    void templateColumnIsSystemFallsToZero() throws Exception {
        Fixture f = Fixture.create();
        List<STableColumnConfigVo> submitted = f.templateNodes();
        submitted.forEach(node -> node.setPage_code(f.pageCode));
        submitted.get(0).setIs_system(true);

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            f.service.saveListAndReturn(submitted);

            STableColumnConfigEntity first = f.capturedInserts(15).stream()
                .filter(row -> submitted.get(0).getName().equals(row.getName()))
                .findFirst().orElseThrow();
            assertEquals(Boolean.FALSE, first.getIs_system(), "系统列标记只管自定义列，模板列传上来也要落 0");
        }
    }

    @Test
    void resetKeepsFifteenRows() throws Exception {
        Fixture f = Fixture.create();
        List<STableColumnConfigVo> submitted = f.templateNodes();

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            f.service.resetTableColumnsAndReturn(submitted, f.pageCode);

            List<STableColumnConfigEntity> written = f.capturedInserts(15);
            assertEquals(15, written.size(), "重置后仍是 11 模板 + 4 系统列");
            List<String> names = written.stream().map(STableColumnConfigEntity::getName).toList();
            assertEquals(true, names.contains("custom_bd00f08e6e6b4b9c85b962fe5b359a51"), "系统列原样保留");
            assertEquals(true, names.contains("custom_d2b3c5cdda184a508ce9213f7cbed4d4"), "系统列原样保留");
        }
    }

    @Test
    void resetKeepsSystemPanels() throws Exception {
        Fixture f = Fixture.create();
        List<STableColumnConfigVo> submitted = f.templateNodes();

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            f.service.resetTableColumnsAndReturn(submitted, f.pageCode);

            ArgumentCaptor<List<String>> keep = ArgumentCaptor.forClass(List.class);
            verify(f.renderService).removeUnused(eq(f.tableCode), keep.capture());
            verify(f.renderService, never()).deleteByTableCode(any());
            assertEquals(true, keep.getValue().containsAll(f.systemNames()), "系统列的编排不能被当成无用编排删掉");
        }
    }

    @Test
    void deletingCustomColumnDropsItsPanel() throws Exception {
        Fixture f = Fixture.create();
        List<STableColumnConfigVo> submitted = f.templateNodes();
        submitted.forEach(node -> node.setPage_code(f.pageCode));
        submitted.add(f.customNode("custom_normal0000000000000000000001", "普通自定义列"));
        // 少传这一列，等价于使用者删掉了它

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            f.service.saveListAndReturn(submitted.subList(0, submitted.size() - 1));

            ArgumentCaptor<List<String>> keep = ArgumentCaptor.forClass(List.class);
            verify(f.renderService).removeUnused(eq(f.tableCode), keep.capture());
            assertEquals(false, keep.getValue().contains("custom_normal0000000000000000000001"),
                "被删掉的普通自定义列不能留在保留名单里");
            assertEquals(true, keep.getValue().containsAll(f.systemNames()), "系统列的编排仍要保留");
        }
    }

    @Test
    void listFallsBackToSystemDefaultsWhenPersonalEmpty() throws Exception {
        STableColumnConfigMapper configMapper = mock(STableColumnConfigMapper.class);
        STableColumnConfigServiceImpl service = new STableColumnConfigServiceImpl();
        inject(service, "mapper", configMapper);
        STableColumnConfigVo defaultRow = new STableColumnConfigVo();
        defaultRow.setId(301);
        defaultRow.setName("code");
        defaultRow.setLabel("系统默认编码");
        defaultRow.setIs_group(0);

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
            when(configMapper.listWithDetails(any(), eq(STAFF_ID))).thenReturn(List.of());
            when(configMapper.listWithDetails(any(), eq(0L))).thenReturn(List.of(defaultRow));

            List<STableColumnConfigVo> result = service.list(new STableColumnConfigVo());

            assertEquals(1, result.size());
            assertEquals("系统默认编码", result.get(0).getLabel(), "未保存过个人列配置时使用系统默认列数据");
            verify(configMapper).listWithDetails(any(), eq(0L));
        }
    }

    @Test
    void saveSystemDefaultWritesDefaultsAndCurrentStaff() throws Exception {
        Fixture f = Fixture.create();
        List<STableColumnConfigVo> submitted = f.allRows();
        submitted.forEach(row -> row.setPage_code(f.pageCode));

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            f.service.saveSystemDefaultAndReturn(submitted);

            ArgumentCaptor<STableColumnConfigEntity> captor = ArgumentCaptor.forClass(STableColumnConfigEntity.class);
            verify(f.configMapper, times(30)).insert(captor.capture());
            List<STableColumnConfigEntity> written = captor.getAllValues();
            assertEquals(true, written.subList(0, 15).stream().allMatch(row -> Long.valueOf(0L).equals(row.getStaff_id())),
                "整份列清单先写入员工ID为 0 的系统默认");
            assertEquals(true, written.subList(15, 30).stream().allMatch(row -> STAFF_ID.equals(row.getStaff_id())),
                "同时写入当前员工使保存结果立即生效");
            verify(f.renderService).savePanels(eq(0L), eq(f.tableCode), anyMap(), anyMap());
            verify(f.renderService).removeUnused(eq(0L), eq(f.tableCode), anyList());
            verify(f.renderService).savePanels(eq(f.tableCode), anyMap(), anyMap());
            verify(f.renderService).removeUnused(eq(f.tableCode), anyList());
        }
    }

    @Test
    void resetUsesSystemDefaultSnapshotIncludingHiddenAndRenamedColumns() throws Exception {
        Fixture f = Fixture.create();
        List<STableColumnConfigVo> defaults = f.allRows();
        defaults.get(0).setLabel("系统默认序号");
        defaults.get(0).setIs_enable(false);
        defaults.get(1).setPin("left");
        when(f.configMapper.listWithDetails(any(), eq(0L))).thenReturn(defaults);

        try (MockedStatic<SecurityUtil> security = mockStatic(SecurityUtil.class)) {
            security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);

            f.service.resetTableColumnsAndReturn(f.templateNodes(), f.pageCode);

            ArgumentCaptor<STableColumnConfigEntity> captor = ArgumentCaptor.forClass(STableColumnConfigEntity.class);
            verify(f.configMapper, times(15)).insert(captor.capture());
            List<STableColumnConfigEntity> written = captor.getAllValues();
            assertEquals(true, written.stream().allMatch(row -> STAFF_ID.equals(row.getStaff_id())),
                "有系统默认时恢复默认只重建当前员工的个人配置");
            STableColumnConfigEntity first = written.get(0);
            assertEquals("系统默认序号", first.getLabel(), "重置回到系统默认的列名称");
            assertEquals(Boolean.FALSE, first.getIs_enable(), "系统默认里隐藏的列恢复后仍隐藏");
            assertEquals("left", written.get(1).getPin(), "固定位置跟随系统默认快照");
            verify(f.renderService).removeUnused(eq(f.tableCode), anyList());
        }
    }

    /**
     * 一套替身环境：库里有 11 个模板列 + 4 个系统自定义列，页面固定为 P1 / T1。
     */
    private static class Fixture {

        private final String pageCode = "P1";
        private final String tableCode = "T1";
        private final STableColumnConfigMapper configMapper = mock(STableColumnConfigMapper.class);
        private final STableColumnRenderMapper renderMapper = mock(STableColumnRenderMapper.class);
        private final STableConfigMapper tableMapper = mock(STableConfigMapper.class);
        private final ISTableColumnRenderService renderService = mock(ISTableColumnRenderService.class);
        private final STableColumnConfigServiceImpl service = new STableColumnConfigServiceImpl();

        private static Fixture create() throws Exception {
            Fixture f = new Fixture();

            STableConfigVo tableConfig = new STableConfigVo();
            tableConfig.setId(1);
            tableConfig.setCode(f.tableCode);
            tableConfig.setPage_code(f.pageCode);
            when(f.tableMapper.get(any())).thenReturn(tableConfig);
            when(f.configMapper.selectNameByTableCode(eq(f.tableCode), any()))
                .thenAnswer(invocation -> invocation.getArgument(1));
            when(f.configMapper.list(any(), eq(STAFF_ID))).thenReturn(f.allRows());
            when(f.configMapper.listWithDetails(any(), eq(STAFF_ID))).thenReturn(f.allRows());

            inject(f.service, "mapper", f.configMapper);
            inject(f.service, "detailMapper", mock(STableColumnConfigDetailMapper.class));
            inject(f.service, "sTableConfigMapper", f.tableMapper);
            inject(f.service, "sPagesMapper", mock(SPagesMapper.class));
            inject(f.service, "renderService", f.renderService);
            return f;
        }

        /** 请求里只提交模板列，系统列故意漏传 */
        private List<STableColumnConfigVo> templateNodes() {
            List<STableColumnConfigVo> nodes = new java.util.ArrayList<>();
            nodes.add(node("#", "序号", "0"));
            nodes.add(node("items", "键值预览", "0"));
            nodes.add(node("descr", "说明", "0"));
            nodes.add(node("c_time", "创建时间", "0"));
            nodes.add(node("code", "字典类型编码", "0"));
            nodes.add(node("name", "字典类型名称", "0"));
            nodes.add(node("c_name", "创建人", "0"));
            nodes.add(node("u_name", "更新人", "0"));
            nodes.add(node("is_del", "启用状态", "0"));
            nodes.add(node("u_time", "更新时间", "0"));
            nodes.add(node("操作", "操作", "1"));
            return nodes;
        }

        private List<String> systemNames() {
            return List.of(
                "custom_bd00f08e6e6b4b9c85b962fe5b359a51",
                "custom_c3ef091541f64c1ab914afd9b7574453",
                "custom_cc0c5ace2c5748d19f57e3e72167b1ff",
                "custom_d2b3c5cdda184a508ce9213f7cbed4d4");
        }

        private List<STableColumnConfigVo> allRows() {
            List<STableColumnConfigVo> rows = new java.util.ArrayList<>();
            int sort = 0;
            for (String[] pair : new String[][] {
                    {"#", "序号"}, {"items", "键值预览"}, {"descr", "说明"}, {"c_time", "创建时间"},
                    {"code", "字典类型编码"}, {"name", "字典类型名称"}, {"c_name", "创建人"},
                    {"u_name", "更新人"}, {"is_del", "启用状态"}, {"u_time", "更新时间"}, {"操作", "操作"}}) {
                STableColumnConfigVo row = node(pair[0], pair[1], "操作".equals(pair[0]) ? "1" : "0");
                row.setId(100 + sort);
                row.setSort(sort);
                row.setIs_enable(true);
                rows.add(row);
                sort++;
            }
            int systemSort = 7;
            for (String name : systemNames()) {
                STableColumnConfigVo row = node(name, name, "2");
                row.setId(200 + systemSort);
                row.setSort(systemSort);
                row.setIs_system(true);
                // 字典标识这一列被使用者设成不显示
                row.setIs_enable(!"custom_bd00f08e6e6b4b9c85b962fe5b359a51".equals(name));
                rows.add(row);
            }
            return rows;
        }

        private STableColumnConfigVo customNode(String name, String label) {
            STableColumnConfigVo node = node(name, label, "2");
            node.setRender(new STableColumnRenderVo());
            return node;
        }

        private STableColumnConfigVo node(String name, String label, String columnType) {
            STableColumnConfigVo node = new STableColumnConfigVo();
            node.setName(name);
            node.setLabel(label);
            node.setColumn_type(columnType);
            node.setIs_group(0);
            return node;
        }

        private List<STableColumnConfigEntity> capturedInserts(int expected) {
            ArgumentCaptor<STableColumnConfigEntity> captor =
                ArgumentCaptor.forClass(STableColumnConfigEntity.class);
            verify(configMapper, times(expected)).insert(captor.capture());
            return captor.getAllValues();
        }
    }

    /**
     * 按字段名往被测对象里塞替身，父类里的字段也要能找到。
     */
    private static void inject(Object target, String name, Object value) throws Exception {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                type = type.getSuperclass();
            }
        }
        throw new IllegalStateException("没有这个字段：" + name);
    }
}
