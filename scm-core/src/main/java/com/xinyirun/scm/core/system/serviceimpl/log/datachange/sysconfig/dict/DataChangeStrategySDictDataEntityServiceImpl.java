package com.xinyirun.scm.core.system.serviceimpl.log.datachange.sysconfig.dict;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.JSONWriter;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictDataEntity;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.xinyirun.scm.bean.system.vo.clickhouse.log.SLogDataChangeDetailVo;
import com.xinyirun.scm.bean.system.vo.master.user.MStaffVo;
import com.xinyirun.scm.bean.system.vo.sys.log.datachange.SDataChangeLogDetailVo;
import com.xinyirun.scm.bean.utils.annotation.AnnotationUtil;
import com.xinyirun.scm.core.system.mapper.master.user.MStaffMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictDataMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictTypeMapper;
import com.xinyirun.scm.core.system.service.log.datachange.IDataChangeStrategyService;
import com.xinyirun.scm.core.system.serviceimpl.log.datachange.LogChangeBaseServiceImpl;
import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.mapping.BoundSql;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 字典数据表的变更记录。
 *
 * 字典数据是挂在某个字典类型下面的键值条目。维护页面上用户增删改的是条目，
 * 但事后想追查的是"某个字典类型的条目被谁改过"，所以这里的单号不用条目自己的编码，
 * 而是取所属字典类型的编码，与字典类型表的记录排在同一串单号下，方便连起来看。
 *
 * 本类由 MyBatis 拦截器按实体注解反射调用，取值的四条路径与新增、修改、删除对应。
 */
@Service
public class DataChangeStrategySDictDataEntityServiceImpl
        extends LogChangeBaseServiceImpl implements IDataChangeStrategyService {

    /** 按用户主键查姓名，记录里显示操作人姓名 */
    @Autowired
    MStaffMapper staffMapper;

    /** 按主键回查条目旧值，修改前的内容与删除前的内容只能从这里拿 */
    @Autowired
    SDictDataMapper dictDataMapper;

    /** 按所属类型主键查字典类型编码，用于填单号 */
    @Autowired
    SDictTypeMapper dictTypeMapper;

    /**
     * 新增字典数据。
     *
     * 新增时入参就是待写入的实体，字段值已经是最终值，直接组记录。
     */
    @Override
    public SDataChangeLogDetailVo getDataChangeVoByInsert(BoundSql boundSql) {
        Object parameterObject = readEntityArgument(boundSql);
        if (!(parameterObject instanceof SDictDataEntity entity)) {
            return null;
        }
        return buildDetailVo(entity);
    }

    /**
     * 修改前的旧值。
     *
     * 入参只带新值，旧值只能按主键回查。查不到说明这一行已不存在，
     * 此时没有旧值可记，返回空让消费端跳过这一侧。
     */
    @Override
    public SDataChangeLogDetailVo getDataChangeVoByUpdateBefore(BoundSql boundSql) {
        Object parameterObject = readEntityArgument(boundSql);
        if (!(parameterObject instanceof SDictDataEntity condition) || condition.getId() == null) {
            return null;
        }
        SDictDataEntity entity = dictDataMapper.selectById(condition.getId());
        if (entity == null) {
            return null;
        }
        return buildDetailVo(entity);
    }

    /**
     * 修改后的新值。
     *
     * 入参已带新值，直接用，省一次查询，也保证记录与真正执行的语句一致。
     */
    @Override
    public SDataChangeLogDetailVo getDataChangeVoByUpdateAfter(BoundSql boundSql) {
        Object parameterObject = readEntityArgument(boundSql);
        if (!(parameterObject instanceof SDictDataEntity entity)) {
            return null;
        }
        return buildDetailVo(entity);
    }

    /**
     * 删除字典数据。
     *
     * 删除入参只有主键，传递形式可能是实体、数字或字符串，逐一识别；
     * 拿到主键后回查整行，否则删除之后页面上看不到被删掉的内容。
     */
    @Override
    public SDataChangeLogDetailVo getDataChangeVoByDelete(BoundSql boundSql) {
        Object parameterObject = readEntityArgument(boundSql);
        Long id = null;
        if (parameterObject instanceof SDictDataEntity entity) {
            id = entity.getId();
        } else if (parameterObject instanceof Number number) {
            id = number.longValue();
        } else if (parameterObject != null) {
            try {
                id = Long.valueOf(String.valueOf(parameterObject));
            } catch (NumberFormatException e) {
                // 不是数字说明传进来的不是主键，放弃记录，不要让日志影响正常删除
                return null;
            }
        }
        if (id == null) {
            return null;
        }
        SDictDataEntity entity = dictDataMapper.selectById(id);
        if (entity == null) {
            return null;
        }
        return buildDetailVo(entity);
    }

    /**
     * 从 MyBatis 的参数对象里取出本次要记录的实体。
     *
     * MyBatis-Plus 不同写入路径传参形式不同：批量保存、批量修改、批量软删除放在键为 et 的映射里；
     * 单条按主键修改同时放了 et 与 param1；单条新增与批量保存直接传实体本身。
     * 只认其中一种，另一条路径就会静默没有任何记录，排序上移下移和批量导入正是走批量路径。
     *
     * 用 containsKey 判断而不用 get：映射里没有这个键时 get 会抛异常，
     * 异常在拦截器里被吞掉，结果是既没有记录也没有提示。
     */
    private Object readEntityArgument(BoundSql boundSql) {
        Object parameterObject = boundSql.getParameterObject();
        if (parameterObject instanceof MapperMethod.ParamMap<?> paramMap) {
            if (paramMap.containsKey(Constants.ENTITY)) {
                parameterObject = paramMap.get(Constants.ENTITY);
            } else if (paramMap.containsKey("param1")) {
                parameterObject = paramMap.get("param1");
            } else {
                parameterObject = null;
            }
        }
        return parameterObject;
    }

    /**
     * 组装一条明细记录。
     *
     * 四条写入路径共用同一份组装逻辑，保证同一次修改在页面上的展示方式一致。
     * 各字段的用途：
     * 单号：所属字典类型的编码，页面上按它搜索某个字典类型下的全部变更；
     * 结果内容：整行字段的 JSON，页面据此并列显示改前与改后；
     * 结果类型：实体类名，消费端靠它把 JSON 还原成对象才能逐字段比较；
     * 列清单：从实体注解读出列名与中文名的对应关系，中文名改注解即可同步；
     * 表主键：定位具体是哪个条目，日志表该列是有符号整型，因此按整型写入；
     * 操作人：主键与姓名都记，主键用于追查，姓名用于页面显示。
     */
    private SDataChangeLogDetailVo buildDetailVo(SDictDataEntity entity) {
        SDataChangeLogDetailVo vo = new SDataChangeLogDetailVo();
        vo.setOrder_code(readOwnerTypeCode(entity.getDict_type_id()));
        vo.setClass_name(this.getClass().getCanonicalName());
        vo.setResult(JSON.toJSONString(entity, JSONWriter.Feature.LargeObject));
        vo.setResult_bean_name(entity.getClass().getCanonicalName());
        vo.setTableColumns(AnnotationUtil.getFieldNameAndDataChageLabel(entity));
        vo.setU_id(entity.getU_id());
        vo.setU_time(entity.getU_time());
        vo.setTable_id(entity.getId() == null ? null : entity.getId().intValue());
        vo.setEntity_name(SDictDataEntity.class.getName());
        if (entity.getU_id() != null) {
            MStaffVo staffVo = staffMapper.getDetail(entity.getU_id());
            if (staffVo != null) {
                vo.setU_name(staffVo.getName());
            }
        }
        return vo;
    }

    /**
     * 取条目所属字典类型的编码。
     *
     * 条目本身也有编码，但同一个编码在不同字典类型下可能重复，
     * 只有配上所属类型的编码才能唯一确定是哪个字典。类型被删或主键为空时返回空，不抛异常。
     */
    private String readOwnerTypeCode(Long dictTypeId) {
        if (dictTypeId == null) {
            return null;
        }
        SDictTypeEntity type = dictTypeMapper.selectById(dictTypeId);
        return type == null ? null : type.getCode();
    }

    /** 按条目主键取单号，接口要求实现；当前系统没有调用方 */
    @Override
    public String getOrderCode(Integer id) {
        if (id == null) {
            return null;
        }
        SDictDataEntity entity = dictDataMapper.selectById(id.longValue());
        return entity == null ? null : readOwnerTypeCode(entity.getDict_type_id());
    }

    /** 创建时间字段的展示。时间列不走注解里的扩展名，因此单独提供 */
    @Override
    public SLogDataChangeDetailVo getCTimeExtension(String param, String _json_data, String clm_name, String clm_label) {
        return buildTimeColumnVo(_json_data, clm_name, clm_label, true);
    }

    /** 修改时间字段的展示，与创建时间同理 */
    @Override
    public SLogDataChangeDetailVo getUTimeExtension(String param, String _json_data, String clm_name, String clm_label) {
        return buildTimeColumnVo(_json_data, clm_name, clm_label, false);
    }

    /**
     * 组装时间列的展示内容。
     *
     * 创建时间与修改时间由框架写库时自动填充，调用方传来的 JSON 里多为空值或旧值，
     * 直接用会显示成空白或错误时间。按主键回查数据库，用真实写入的时间，
     * 页面显示才与数据库一致。查不到就不填，页面显示为空。
     */
    private SLogDataChangeDetailVo buildTimeColumnVo(String _json_data, String clm_name, String clm_label, boolean create) {
        SLogDataChangeDetailVo vo = new SLogDataChangeDetailVo();
        vo.setClm_name(clm_name);
        vo.setClm_label(clm_label);
        if (Objects.isNull(_json_data)) {
            return vo;
        }
        SDictDataEntity entity = JSONObject.parseObject(_json_data, SDictDataEntity.class);
        SDictDataEntity db = dictDataMapper.selectById(entity.getId());
        if (db != null) {
            LocalDateTime time = create ? db.getC_time() : db.getU_time();
            vo.setNew_value(time);
            vo.setOld_value(time);
        }
        return vo;
    }
}
