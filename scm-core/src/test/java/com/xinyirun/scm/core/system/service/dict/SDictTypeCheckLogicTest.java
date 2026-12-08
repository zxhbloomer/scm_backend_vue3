package com.xinyirun.scm.core.system.service.dict;

import com.xinyirun.scm.bean.system.ao.result.CheckResultAo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeVo;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictTypeMapper;
import com.xinyirun.scm.core.system.serviceimpl.sys.config.dict.SDictTypeServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 字典类型编码查重的判定口径。
 *
 * 新增时库里已有一条同编码记录就算重复；修改时命中自己那条不算，命中别人的才算。
 */
@ExtendWith(MockitoExtension.class)
class SDictTypeCheckLogicTest {

    @Mock
    private SDictTypeMapper mapper;

    @InjectMocks
    private SDictTypeServiceImpl service;

    private SDictTypeVo row(Long id) {
        SDictTypeVo vo = new SDictTypeVo();
        vo.setId(id);
        vo.setCode("ai_flow");
        return vo;
    }

    @Test
    @DisplayName("新增时库里已有一条同编码记录，判定为重复")
    void insertRejectsExistingCode() {
        when(mapper.selectByCode("ai_flow", null)).thenReturn(List.of(row(1L)));
        CheckResultAo cr = service.checkLogic("ai_flow", null);
        assertFalse(cr.isSuccess());
    }

    @Test
    @DisplayName("修改时库里只有自己那一条，不判定为重复")
    void updateAllowsSelfOnly() {
        // 自身那条由 SQL 的 t.id <> p2 排除，查回来是空列表
        when(mapper.selectByCode("ai_flow", 7L)).thenReturn(List.of());
        CheckResultAo cr = service.checkLogic("ai_flow", 7L);
        assertTrue(cr.isSuccess());
    }

    @Test
    @DisplayName("修改时查到别人的同编码记录，判定为重复")
    void updateRejectsOtherRecord() {
        when(mapper.selectByCode("ai_flow", 7L)).thenReturn(List.of(row(9L)));
        CheckResultAo cr = service.checkLogic("ai_flow", 7L);
        assertFalse(cr.isSuccess());
    }
}
