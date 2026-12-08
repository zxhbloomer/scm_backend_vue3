package com.xinyirun.scm.core.system.service.dict;

import com.xinyirun.scm.bean.entity.sys.config.dict.SDictDataEntity;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictDataVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeVo;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.common.exception.system.UpdateErrorException;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictDataMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictTypeMapper;
import com.xinyirun.scm.core.system.serviceimpl.sys.config.dict.SDictTypeServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 字典类型保存时，键值明细的逐行写入规则。
 *
 * 排序号按行序从 1 开始重算；有 id 的行更新、无 id 的行新增；行必须属于当前类型；同类型下键不能重复。
 */
@ExtendWith(MockitoExtension.class)
class SDictTypeSaveItemsTest {

    @Mock
    private SDictTypeMapper mapper;

    @Mock
    private SDictDataMapper dictDataMapper;

    @InjectMocks
    private SDictTypeServiceImpl service;

    private SDictTypeVo typeVo(Long id) {
        SDictTypeVo vo = new SDictTypeVo();
        vo.setId(id);
        vo.setCode("ai_flow");
        vo.setName("AI 工作流分类");
        return vo;
    }

    private SDictDataVo itemVo(Long id, String value) {
        SDictDataVo vo = new SDictDataVo();
        vo.setId(id);
        vo.setDict_value(value);
        vo.setLabel(value);
        return vo;
    }

    @Test
    @DisplayName("新增时把键值明细一起写入，排序号按行序从 1 开始")
    void insertAlsoSavesItems() {
        when(mapper.insert(any(SDictTypeEntity.class))).thenAnswer(inv -> {
            inv.getArgument(0, SDictTypeEntity.class).setId(100L);
            return 1;
        });
        SDictTypeVo vo = typeVo(null);
        vo.setDictDataList(List.of(itemVo(null, "sql_agent"), itemVo(null, "report_writer")));

        service.insert(vo);

        ArgumentCaptor<SDictDataEntity> captor = ArgumentCaptor.forClass(SDictDataEntity.class);
        verify(dictDataMapper, times(2)).insert(captor.capture());
        List<SDictDataEntity> saved = captor.getAllValues();
        assertEquals(Integer.valueOf(1), saved.get(0).getSort());
        assertEquals(Integer.valueOf(2), saved.get(1).getSort());
        assertEquals(Long.valueOf(100L), saved.get(0).getDict_type_id());
        assertEquals("ai_flow", saved.get(0).getCode());
        assertEquals(Boolean.FALSE, saved.get(0).getIs_del());
        assertEquals(Long.valueOf(100L), vo.getId());
    }

    @Test
    @DisplayName("修改时已入库的行走更新，排序号重排")
    void updateSavesItemsInOrder() {
        when(mapper.selectByCode("ai_flow", null)).thenReturn(List.of(typeVo(7L)));
        when(mapper.updateById(any(SDictTypeEntity.class))).thenReturn(1);
        when(dictDataMapper.selectId(55L)).thenReturn(foreignItem(55L, 7L));
        when(dictDataMapper.selectByDictValue(anyString(), any(), any())).thenReturn(List.of());
        when(dictDataMapper.updateById(any(SDictDataEntity.class))).thenReturn(1);
        SDictTypeVo vo = typeVo(7L);
        vo.setDictDataList(List.of(itemVo(55L, "sql_agent")));

        service.update(vo);

        ArgumentCaptor<SDictDataEntity> captor = ArgumentCaptor.forClass(SDictDataEntity.class);
        verify(dictDataMapper).updateById(captor.capture());
        SDictDataEntity saved = captor.getValue();
        assertEquals(Integer.valueOf(1), saved.getSort());
        assertEquals(Long.valueOf(7L), saved.getDict_type_id());
        assertEquals("ai_flow", saved.getCode());
    }

    @Test
    @DisplayName("提交的键值行不属于当前类型时拒绝保存")
    void foreignRowIsRejected() {
        when(mapper.selectByCode("ai_flow", null)).thenReturn(List.of(typeVo(7L)));
        when(mapper.updateById(any(SDictTypeEntity.class))).thenReturn(1);
        when(dictDataMapper.selectId(55L)).thenReturn(foreignItem(55L, 9L));
        SDictTypeVo vo = typeVo(7L);
        vo.setDictDataList(List.of(itemVo(55L, "sql_agent")));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.update(vo));
        assertTrue(ex.getMessage().contains("不匹配"));
    }

    @Test
    @DisplayName("同一类型下键重复时拒绝保存")
    void duplicateDictValueIsRejected() {
        when(mapper.selectByCode("ai_flow", null)).thenReturn(List.of(typeVo(7L)));
        when(mapper.updateById(any(SDictTypeEntity.class))).thenReturn(1);
        SDictDataEntity exists = new SDictDataEntity();
        exists.setId(88L);
        when(dictDataMapper.selectByDictValue(anyString(), any(), any())).thenReturn(List.of(exists));
        SDictTypeVo vo = typeVo(7L);
        vo.setDictDataList(List.of(itemVo(null, "sql_agent")));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.update(vo));
        assertTrue(ex.getMessage().contains("重复"));
    }

    @Test
    @DisplayName("键值行在别处被改过时不能当成功")
    void itemUpdateZeroRowsIsRejected() {
        when(mapper.selectByCode("ai_flow", null)).thenReturn(List.of(typeVo(7L)));
        when(mapper.updateById(any(SDictTypeEntity.class))).thenReturn(1);
        when(dictDataMapper.selectId(55L)).thenReturn(foreignItem(55L, 7L));
        when(dictDataMapper.selectByDictValue(anyString(), any(), any())).thenReturn(List.of());
        when(dictDataMapper.updateById(any(SDictDataEntity.class))).thenReturn(0);
        SDictTypeVo vo = typeVo(7L);
        vo.setDictDataList(List.of(itemVo(55L, "sql_agent")));

        UpdateErrorException ex = assertThrows(UpdateErrorException.class, () -> service.update(vo));
        assertTrue(ex.getMessage().contains("已被修改"));
    }

    private SDictDataVo foreignItem(Long id, Long typeId) {
        SDictDataVo vo = new SDictDataVo();
        vo.setId(id);
        vo.setDict_type_id(typeId);
        return vo;
    }
}
