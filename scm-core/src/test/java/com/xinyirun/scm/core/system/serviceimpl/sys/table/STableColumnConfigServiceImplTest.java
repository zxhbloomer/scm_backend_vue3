package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnRenderVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnRenderMapper;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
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
