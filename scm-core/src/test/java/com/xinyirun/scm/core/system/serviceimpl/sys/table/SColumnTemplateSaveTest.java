package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.entity.master.user.MUserEntity;
import com.xinyirun.scm.bean.entity.sys.table.SColumnTemplateEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.SColumnTemplateVo;
import com.xinyirun.scm.bean.system.bo.session.user.system.UserSessionBo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.SColumnTemplateMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 模板保存的行为检查。
 *
 * <p>不起 Spring 容器：mapper 用替身，登录人用 Mockito 静态替身（与既有的
 * STableColumnConfigServiceImplTest 同一写法）。守六件事：校验在写库之前；覆盖不改归属且保留
 * 创建审计；覆盖不许换页面标识；新增写全四个审计列；系统模板归属固定 0 且只有业务管理员能换内容；
 * 同名自动加副本序号。
 */
class SColumnTemplateSaveTest {

    private static final String PAGE_CODE = "dict_type_list";
    private static final Long STAFF_ID = 9L;
    private static final Long USER_ID = 77L;
    private static final String COPY_SUFFIX = "副本";

    private SColumnTemplateMapper mapper;
    private SColumnTemplateServiceImpl service;

    private MockedStatic<SecurityUtil> security;

    @BeforeEach
    void setUp() throws Exception {
        mapper = mock(SColumnTemplateMapper.class);
        service = new SColumnTemplateServiceImpl();
        setField(service, "sColumnTemplateMapper", mapper);
        security = mockStatic(SecurityUtil.class);
        security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
        security.when(SecurityUtil::getLoginUser_id).thenReturn(USER_ID);
        security.when(SecurityUtil::getUserSession).thenReturn(session(Boolean.TRUE));
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    private static UserSessionBo session(Boolean bizAdmin) {
        MUserEntity user = new MUserEntity();
        user.setIs_biz_admin(bizAdmin);
        UserSessionBo bo = new UserSessionBo();
        bo.setUser_info(user);
        return bo;
    }

    private void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private SColumnTemplateVo request(String name, String payload, Long id, Boolean asSystem) {
        SColumnTemplateVo vo = new SColumnTemplateVo();
        vo.setId(id);
        vo.setPage_code(PAGE_CODE);
        vo.setTpl_name(name);
        vo.setPayload(payload);
        vo.setSave_as_system(asSystem);
        return vo;
    }

    private static final String OK_PAYLOAD =
            "{\"schemaVersion\":1,\"columns\":[{\"label\":\"编码\",\"width\":100,"
                    + "\"panel\":{\"kind\":\"layout\"}}]}";

    @Test
    void rejectsBlankNameBeforeWriting() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.save(request("   ", OK_PAYLOAD, null, Boolean.FALSE)));
        assertEquals("模板名称不能为空", e.getMessage());
        verify(mapper, never()).insert(any(SColumnTemplateEntity.class));
    }

    @Test
    void rejectsBlankPayloadBeforeWriting() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.save(request("字典维护常用列", "", null, Boolean.FALSE)));
        assertEquals("模板内容不能为空", e.getMessage());
        verify(mapper, never()).insert(any(SColumnTemplateEntity.class));
    }

    @Test
    void rejectsPayloadWithoutColumnsArray() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.save(request("字典维护常用列", "{\"schemaVersion\":1}", null, Boolean.FALSE)));
        assertEquals("模板内容格式不支持，请刷新页面后重试", e.getMessage());
        verify(mapper, never()).insert(any(SColumnTemplateEntity.class));
    }

    @Test
    void rejectsMoreThanTwentyColumns() {
        StringBuilder cols = new StringBuilder();
        for (int i = 0; i < 21; i++) {
            if (i > 0) {
                cols.append(",");
            }
            cols.append("{\"label\":\"c").append(i).append("\",\"panel\":null}");
        }
        String payload = "{\"schemaVersion\":1,\"columns\":[" + cols + "]}";

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.save(request("二十列", payload, null, Boolean.FALSE)));
        assertEquals("一套模板的列数要在 1 到 20 之间", e.getMessage());
        verify(mapper, never()).insert(any(SColumnTemplateEntity.class));
    }

    @Test
    void newTemplateWritesAllFourAuditColumns() {
        when(mapper.countByName(anyString(), anyLong(), anyInt(), anyString(), anyLong())).thenReturn(0);

        SColumnTemplateVo result = service.save(request("字典维护常用列", OK_PAYLOAD, null, Boolean.FALSE));

        ArgumentCaptor<SColumnTemplateEntity> captor = ArgumentCaptor.forClass(SColumnTemplateEntity.class);
        verify(mapper).insert(captor.capture());
        SColumnTemplateEntity entity = captor.getValue();

        assertNotNull(entity.getC_time(), "新建必须写创建时间");
        assertNotNull(entity.getU_time(), "新建必须写更新时间，否则列表排序沉底");
        assertEquals(USER_ID.longValue(), entity.getC_id().longValue());
        assertEquals(USER_ID.longValue(), entity.getU_id().longValue());
        assertEquals(STAFF_ID.longValue(), entity.getStaff_id().longValue());
        assertEquals(0, entity.getIs_system().intValue());
        assertEquals(1, entity.getColumn_count().intValue());
        assertEquals("字典维护常用列", result.getTpl_name());
        assertEquals(1, result.getColumn_count().intValue());
    }

    @Test
    void overwriteKeepsOwnerAndCreateAudit() {
        SColumnTemplateVo old = new SColumnTemplateVo();
        old.setId(12L);
        old.setPage_code(PAGE_CODE);
        old.setStaff_id(STAFF_ID);
        old.setIs_system(0);
        old.setTpl_name("字典维护常用列");
        old.setC_time(LocalDateTime.of(2026, 11, 20, 10, 0));
        old.setC_id(5L);
        when(mapper.selectVoById(12L)).thenReturn(old);
        when(mapper.countByName(anyString(), anyLong(), anyInt(), anyString(), anyLong())).thenReturn(0);

        service.save(request("字典维护常用列", OK_PAYLOAD, 12L, Boolean.FALSE));

        ArgumentCaptor<SColumnTemplateEntity> captor = ArgumentCaptor.forClass(SColumnTemplateEntity.class);
        verify(mapper).updateById(captor.capture());
        SColumnTemplateEntity entity = captor.getValue();

        assertEquals(LocalDateTime.of(2026, 11, 20, 10, 0), entity.getC_time(), "覆盖不能清掉创建时间");
        assertEquals(5L, entity.getC_id().longValue(), "覆盖不能清掉创建人");
        assertEquals(USER_ID.longValue(), entity.getU_id().longValue());
        assertEquals(STAFF_ID.longValue(), entity.getStaff_id().longValue(), "覆盖不改归属");
        assertEquals(0, entity.getIs_system().intValue(), "覆盖不改归属");
    }

    @Test
    void adminCoversSystemTemplateKeepingNameAndOwner() {
        SColumnTemplateVo sys = new SColumnTemplateVo();
        sys.setId(30L);
        sys.setPage_code(PAGE_CODE);
        sys.setIs_system(1);
        sys.setStaff_id(0L);
        sys.setTpl_name("字典标识");
        sys.setC_time(LocalDateTime.of(2026, 12, 3, 19, 15, 8));
        sys.setC_id(1L);
        when(mapper.selectVoById(30L)).thenReturn(sys);

        service.save(request("改个名字试试", OK_PAYLOAD, 30L, Boolean.FALSE));

        ArgumentCaptor<SColumnTemplateEntity> captor = ArgumentCaptor.forClass(SColumnTemplateEntity.class);
        verify(mapper).updateById(captor.capture());
        SColumnTemplateEntity entity = captor.getValue();
        assertEquals("字典标识", entity.getTpl_name(), "系统模板只换内容，名称不能被改掉");
        assertEquals(0L, entity.getStaff_id().longValue(), "系统模板归属固定 0");
        assertEquals(1, entity.getIs_system().intValue());
        assertEquals(OK_PAYLOAD, entity.getPayload());
        assertEquals(LocalDateTime.of(2026, 12, 3, 19, 15, 8), entity.getC_time(), "覆盖不能清掉创建时间");
    }

    @Test
    void refusesCoveringSystemTemplateForNonAdmin() {
        security.when(SecurityUtil::getUserSession).thenReturn(session(Boolean.FALSE));
        SColumnTemplateVo sys = new SColumnTemplateVo();
        sys.setId(30L);
        sys.setPage_code(PAGE_CODE);
        sys.setIs_system(1);
        sys.setStaff_id(0L);
        when(mapper.selectVoById(30L)).thenReturn(sys);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.save(request("字典维护常用列", OK_PAYLOAD, 30L, Boolean.FALSE)));
        assertEquals("无权修改系统模板，请另存为我的模板", e.getMessage());
        verify(mapper, never()).updateById(any(SColumnTemplateEntity.class));
    }

    @Test
    void refusesCoveringOthersTemplate() {
        SColumnTemplateVo other = new SColumnTemplateVo();
        other.setId(31L);
        other.setPage_code(PAGE_CODE);
        other.setIs_system(0);
        other.setStaff_id(8L);
        when(mapper.selectVoById(31L)).thenReturn(other);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.save(request("字典维护常用列", OK_PAYLOAD, 31L, Boolean.FALSE)));
        assertEquals("只能操作自己的模板", e.getMessage());
    }

    @Test
    void refusesOverwriteChangingOwnership() {
        SColumnTemplateVo mine = new SColumnTemplateVo();
        mine.setId(32L);
        mine.setPage_code(PAGE_CODE);
        mine.setIs_system(0);
        mine.setStaff_id(STAFF_ID);
        when(mapper.selectVoById(32L)).thenReturn(mine);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.save(request("字典维护常用列", OK_PAYLOAD, 32L, Boolean.TRUE)));
        assertEquals("覆盖不能改归属，请另存为我的模板", e.getMessage());
    }

    @Test
    void refusesSystemSaveForNonAdmin() {
        security.when(SecurityUtil::getUserSession).thenReturn(session(Boolean.FALSE));
        when(mapper.countByName(anyString(), anyLong(), anyInt(), anyString(), anyLong())).thenReturn(0);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.save(request("系统模板", OK_PAYLOAD, null, Boolean.TRUE)));
        assertEquals("无权保存为系统模板", e.getMessage());
        verify(mapper, never()).insert(any(SColumnTemplateEntity.class));
    }

    @Test
    void duplicateNameGetsCopySuffix() {
        when(mapper.countByName(eq(PAGE_CODE), eq(STAFF_ID), eq(0), eq("字典维护常用列 " + COPY_SUFFIX), anyLong()))
                .thenReturn(0);
        when(mapper.countByName(eq(PAGE_CODE), eq(STAFF_ID), eq(0), eq("字典维护常用列"), anyLong()))
                .thenReturn(1);

        SColumnTemplateVo result = service.save(request("字典维护常用列", OK_PAYLOAD, null, Boolean.FALSE));

        assertEquals("字典维护常用列 " + COPY_SUFFIX, result.getTpl_name());
    }

    @Test
    void adminSavesSystemTemplateAsShared() {
        when(mapper.countByName(anyString(), anyLong(), anyInt(), anyString(), anyLong())).thenReturn(0);

        SColumnTemplateVo result = service.save(request("系统模板", OK_PAYLOAD, null, Boolean.TRUE));

        ArgumentCaptor<SColumnTemplateEntity> captor = ArgumentCaptor.forClass(SColumnTemplateEntity.class);
        verify(mapper).insert(captor.capture());
        assertEquals(0L, captor.getValue().getStaff_id().longValue(), "系统模板不归个人，归属固定 0");
        assertEquals(1, captor.getValue().getIs_system().intValue());
        assertEquals(1, result.getIs_system().intValue());
    }

    @Test
    void refusesOverwriteWhenPageCodeDiffers() {
        SColumnTemplateVo other = new SColumnTemplateVo();
        other.setId(33L);
        other.setPage_code("another_page");
        other.setIs_system(0);
        other.setStaff_id(STAFF_ID);
        when(mapper.selectVoById(33L)).thenReturn(other);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.save(request("字典维护常用列", OK_PAYLOAD, 33L, Boolean.FALSE)));
        assertEquals("模板不存在或已删除", e.getMessage());
        verify(mapper, never()).updateById(any(SColumnTemplateEntity.class));
    }

    @Test
    void oversizedSampleBecomesNullWithoutError() {
        when(mapper.countByName(anyString(), anyLong(), anyInt(), anyString(), anyLong())).thenReturn(0);
        StringBuilder big = new StringBuilder("{\"code\":\"");
        for (int i = 0; i < 9000; i++) {
            big.append("x");
        }
        big.append("\"}");
        SColumnTemplateVo req = request("大示例", OK_PAYLOAD, null, Boolean.FALSE);
        req.setSample_json(big.toString());

        service.save(req);

        ArgumentCaptor<SColumnTemplateEntity> captor = ArgumentCaptor.forClass(SColumnTemplateEntity.class);
        verify(mapper).insert(captor.capture());
        assertNull(captor.getValue().getSample_json(), "超 8KB 的示例不保存，模板照样存成功");
    }
}
