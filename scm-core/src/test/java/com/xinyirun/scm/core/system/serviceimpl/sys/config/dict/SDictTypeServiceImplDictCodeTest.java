package com.xinyirun.scm.core.system.serviceimpl.sys.config.dict;

import com.xinyirun.scm.bean.entity.sys.config.dict.SDictDataEntity;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.xinyirun.scm.bean.entity.sys.syscode.SCodeEntity;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictDataVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeVo;
import com.xinyirun.scm.common.constant.DictConstant;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.common.exception.system.UpdateErrorException;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictDataMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictTypeMapper;
import com.xinyirun.scm.core.system.service.sys.platform.syscode.ISCodeService;
import com.xinyirun.scm.core.system.serviceimpl.common.autocode.SDictDataAutoCodeServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 字典保存时的编码处理：主表编码写进编码管理表，键值逐行取号，更新不换号 */
@ExtendWith(MockitoExtension.class)
class SDictTypeServiceImplDictCodeTest {

    @Mock private SDictTypeMapper mapper;
    @Mock private SDictDataMapper dictDataMapper;
    @Mock private ISCodeService isCodeService;
    @Mock private SDictDataAutoCodeServiceImpl autoCodeService;
    @InjectMocks private SDictTypeServiceImpl service;

    private SDictTypeVo newType(String code, SDictDataVo... items) {
        SDictTypeVo vo = new SDictTypeVo();
        vo.setCode(code);
        vo.setName("货物分类");
        vo.setDictDataList(List.of(items));
        return vo;
    }

    private SDictDataVo newItem(String key, String label) {
        SDictDataVo vo = new SDictDataVo();
        vo.setDict_value(key);
        vo.setLabel(label);
        return vo;
    }

    private SCodeEntity codeRow(String code) {
        SCodeEntity row = new SCodeEntity();
        row.setCode(code);
        return row;
    }

    private void givenDictTypeRowInCodeTable() {
        SCodeEntity row = codeRow(null);
        row.setType(DictConstant.DICT_SYS_CODE_TYPE_S_DICT_TYPE);
        when(isCodeService.selectByType(eq(DictConstant.DICT_SYS_CODE_TYPE_S_DICT_TYPE), isNull()))
                .thenReturn(List.of(row));
    }

    @Test
    void insert_writesDictTypeCodeIntoSCodeRowAndGivesEachItemItsOwnCode() {
        when(mapper.selectByCode(eq("goods_kind"), isNull())).thenReturn(List.of());
        givenDictTypeRowInCodeTable();
        when(mapper.insert(any(SDictTypeEntity.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, SDictTypeEntity.class).setId(900L);
            return 1;
        });
        when(autoCodeService.autoCode())
                .thenReturn(codeRow("DD202612090001"))
                .thenReturn(codeRow("DD202612090002"));
        when(dictDataMapper.selectByDictValue(anyString(), anyLong(), any())).thenReturn(List.of());

        service.insert(newType("goods_kind", newItem("a", "甲"), newItem("b", "乙")));

        verify(isCodeService).selectByType(eq(DictConstant.DICT_SYS_CODE_TYPE_S_DICT_TYPE), isNull());
        ArgumentCaptor<SCodeEntity> sCode = ArgumentCaptor.forClass(SCodeEntity.class);
        verify(isCodeService).updateById(sCode.capture());
        assertEquals("goods_kind", sCode.getValue().getCode());

        ArgumentCaptor<SDictDataEntity> items = ArgumentCaptor.forClass(SDictDataEntity.class);
        verify(dictDataMapper, times(2)).insert(items.capture());
        assertEquals("DD202612090001", items.getAllValues().get(0).getCode());
        assertEquals("DD202612090002", items.getAllValues().get(1).getCode());
        assertEquals("goods_kind", items.getAllValues().get(0).getDict_type_code());
        assertEquals("goods_kind", items.getAllValues().get(1).getDict_type_code());
        assertEquals(1, items.getAllValues().get(0).getSort());
        assertEquals(2, items.getAllValues().get(1).getSort());
    }

    @Test
    void insert_stopsWhenEncodingTableHasNoDictTypeRow() {
        when(mapper.selectByCode(eq("goods_kind"), isNull())).thenReturn(List.of());
        when(isCodeService.selectByType(eq(DictConstant.DICT_SYS_CODE_TYPE_S_DICT_TYPE), isNull()))
                .thenReturn(List.of());
        when(mapper.insert(any(SDictTypeEntity.class))).thenReturn(1);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.insert(newType("goods_kind", newItem("a", "甲"))));

        assertTrue(error.getMessage().contains("s_dict_type"));
        verify(autoCodeService, never()).autoCode();
        verify(dictDataMapper, never()).insert(any(SDictDataEntity.class));
    }

    @Test
    void insert_stopsWhenAutoCodeThrows() {
        when(mapper.selectByCode(eq("goods_kind"), isNull())).thenReturn(List.of());
        givenDictTypeRowInCodeTable();
        when(mapper.insert(any(SDictTypeEntity.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, SDictTypeEntity.class).setId(900L);
            return 1;
        });
        when(dictDataMapper.selectByDictValue(anyString(), anyLong(), any())).thenReturn(List.of());
        when(autoCodeService.autoCode()).thenThrow(new BusinessException("服务器繁忙，请稍后再试!(s_dict_data)"));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.insert(newType("goods_kind", newItem("a", "甲"))));

        assertTrue(error.getMessage().contains("s_dict_data"));
        verify(dictDataMapper, never()).insert(any(SDictDataEntity.class));
    }

    @Test
    void update_keepsStoredItemCodeAndWritesDictTypeCode() {
        SDictTypeVo stored = new SDictTypeVo();
        stored.setId(1L);
        stored.setCode("goods_kind");
        when(mapper.selectByCode(eq("goods_kind"), isNull())).thenReturn(List.of(stored));
        when(mapper.updateById(any(SDictTypeEntity.class))).thenReturn(1);

        SDictDataVo existing = new SDictDataVo();
        existing.setId(55L);
        existing.setDict_type_id(1L);
        existing.setCode("DD202612080007");
        when(dictDataMapper.selectId(55L)).thenReturn(existing);
        when(dictDataMapper.selectByDictValue(anyString(), anyLong(), any())).thenReturn(List.of());
        when(dictDataMapper.updateById(any(SDictDataEntity.class))).thenReturn(1);

        SDictDataVo item = newItem("sql_agent", "SQL 分析");
        item.setId(55L);
        SDictTypeVo vo = newType("goods_kind", item);
        vo.setId(1L);

        service.update(vo);

        ArgumentCaptor<SDictDataEntity> captor = ArgumentCaptor.forClass(SDictDataEntity.class);
        verify(dictDataMapper).updateById(captor.capture());
        assertEquals("DD202612080007", captor.getValue().getCode());
        assertEquals("goods_kind", captor.getValue().getDict_type_code());
        verify(autoCodeService, never()).autoCode();
    }

    @Test
    void update_rejectsItemBelongingToAnotherDictType() {
        SDictTypeVo stored = new SDictTypeVo();
        stored.setId(1L);
        stored.setCode("goods_kind");
        when(mapper.selectByCode(eq("goods_kind"), isNull())).thenReturn(List.of(stored));
        when(mapper.updateById(any(SDictTypeEntity.class))).thenReturn(1);

        SDictDataVo other = new SDictDataVo();
        other.setId(77L);
        other.setDict_type_id(2L);
        when(dictDataMapper.selectId(77L)).thenReturn(other);

        SDictDataVo item = newItem("x", "叉");
        item.setId(77L);
        SDictTypeVo vo = newType("goods_kind", item);
        vo.setId(1L);

        BusinessException error = assertThrows(BusinessException.class, () -> service.update(vo));

        assertEquals("键值明细与当前字典类型不匹配，请刷新后重试。", error.getMessage());
        verify(dictDataMapper, never()).updateById(any(SDictDataEntity.class));
        verify(autoCodeService, never()).autoCode();
    }

    @Test
    void update_throwsWhenItemRowVanishesBetweenReadAndWrite() {
        SDictTypeVo stored = new SDictTypeVo();
        stored.setId(1L);
        stored.setCode("goods_kind");
        when(mapper.selectByCode(eq("goods_kind"), isNull())).thenReturn(List.of(stored));
        when(mapper.updateById(any(SDictTypeEntity.class))).thenReturn(1);

        SDictDataVo existing = new SDictDataVo();
        existing.setId(55L);
        existing.setDict_type_id(1L);
        existing.setCode("DD202612080007");
        when(dictDataMapper.selectId(55L)).thenReturn(existing);
        when(dictDataMapper.selectByDictValue(anyString(), anyLong(), any())).thenReturn(List.of());
        when(dictDataMapper.updateById(any(SDictDataEntity.class))).thenReturn(0);

        SDictDataVo item = newItem("sql_agent", "SQL 分析");
        item.setId(55L);
        SDictTypeVo vo = newType("goods_kind", item);
        vo.setId(1L);

        UpdateErrorException error = assertThrows(UpdateErrorException.class, () -> service.update(vo));
        assertEquals("键值「sql_agent」已被修改，请刷新后重新编辑。", error.getMessage());
        verify(dictDataMapper).updateById(any(SDictDataEntity.class));
    }

    @Test
    void insert_stopsWhenAnItemHitsDuplicateDictValue() {
        when(mapper.selectByCode(eq("goods_kind"), isNull())).thenReturn(List.of());
        givenDictTypeRowInCodeTable();
        when(mapper.insert(any(SDictTypeEntity.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, SDictTypeEntity.class).setId(900L);
            return 1;
        });
        when(dictDataMapper.selectByDictValue(eq("a"), eq(900L), isNull())).thenReturn(List.of(existingItem()));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.insert(newType("goods_kind", newItem("a", "甲"))));

        assertTrue(error.getMessage().contains("a"));
        verify(autoCodeService, never()).autoCode();
        verify(dictDataMapper, never()).insert(any(SDictDataEntity.class));
    }

    private SDictDataEntity existingItem() {
        SDictDataEntity entity = new SDictDataEntity();
        entity.setId(1L);
        entity.setDict_value("a");
        return entity;
    }
}
