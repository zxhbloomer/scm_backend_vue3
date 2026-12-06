package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.system.bo.session.user.system.UserSessionBo;
import com.xinyirun.scm.bean.entity.master.user.MUserEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.SColumnTemplateVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.SColumnTemplateMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 模板删除的行为检查：id 为空、查不到、非管理员删系统模板、别人的模板都不允许删；
 * 系统模板只有业务管理员能删。
 */
class SColumnTemplateDeleteTest {

    private static final long STAFF_ID = 9L;

    private SColumnTemplateMapper mapper;
    private SColumnTemplateServiceImpl service;
    private MockedStatic<SecurityUtil> security;

    @BeforeEach
    void setUp() throws Exception {
        mapper = mock(SColumnTemplateMapper.class);
        service = new SColumnTemplateServiceImpl();
        set("sColumnTemplateMapper", mapper);
        security = mockStatic(SecurityUtil.class);
        security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    private void set(String name, Object value) throws Exception {
        Field f = SColumnTemplateServiceImpl.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(service, value);
    }

    private static UserSessionBo session(Boolean bizAdmin) {
        MUserEntity user = new MUserEntity();
        user.setIs_biz_admin(bizAdmin);
        UserSessionBo bo = new UserSessionBo();
        bo.setUser_info(user);
        return bo;
    }

    private SColumnTemplateVo tpl(int isSystem, long staffId) {
        SColumnTemplateVo vo = new SColumnTemplateVo();
        vo.setId(15L);
        vo.setIs_system(isSystem);
        vo.setStaff_id(staffId);
        return vo;
    }

    @Test
    void refusesDeletingWhenIdIsNull() {
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.delete(null));

        assertEquals("模板不存在或已删除", e.getMessage());
        verify(mapper, never()).deleteById(any());
    }

    @Test
    void deletesSystemTemplateForBizAdmin() {
        when(mapper.selectVoById(15L)).thenReturn(tpl(1, 0L));
        security.when(SecurityUtil::getUserSession).thenReturn(session(Boolean.TRUE));

        service.delete(15L);

        verify(mapper).deleteById(15L);
    }

    @Test
    void refusesDeletingSystemTemplateForNonAdmin() {
        when(mapper.selectVoById(15L)).thenReturn(tpl(1, 0L));
        security.when(SecurityUtil::getUserSession).thenReturn(session(Boolean.FALSE));

        RuntimeException e = assertThrows(RuntimeException.class, () -> service.delete(15L));

        assertEquals("无权删除系统模板", e.getMessage());
        verify(mapper, never()).deleteById(any());
    }

    @Test
    void refusesDeletingOthersTemplate() {
        when(mapper.selectVoById(15L)).thenReturn(tpl(0, 8L));

        RuntimeException e = assertThrows(RuntimeException.class, () -> service.delete(15L));

        assertEquals("只能操作自己的模板", e.getMessage());
        verify(mapper, never()).deleteById(any());
    }

    @Test
    void deletesOwnTemplate() {
        when(mapper.selectVoById(15L)).thenReturn(tpl(0, STAFF_ID));

        service.delete(15L);

        verify(mapper).deleteById(15L);
    }

    @Test
    void refusesMissingTemplate() {
        when(mapper.selectVoById(15L)).thenReturn(null);

        RuntimeException e = assertThrows(RuntimeException.class, () -> service.delete(15L));

        assertEquals("模板不存在或已删除", e.getMessage());
        verify(mapper, never()).deleteById(any());
    }
}
