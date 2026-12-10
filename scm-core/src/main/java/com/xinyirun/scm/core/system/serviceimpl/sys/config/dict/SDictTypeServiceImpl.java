package com.xinyirun.scm.core.system.serviceimpl.sys.config.dict;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictDataEntity;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.xinyirun.scm.bean.entity.sys.syscode.SCodeEntity;
import com.xinyirun.scm.bean.system.ao.result.CheckResultAo;
import com.xinyirun.scm.bean.system.ao.result.InsertResultAo;
import com.xinyirun.scm.bean.system.ao.result.UpdateResultAo;
import com.xinyirun.scm.bean.system.result.utils.v1.CheckResultUtil;
import com.xinyirun.scm.bean.system.result.utils.v1.InsertResultUtil;
import com.xinyirun.scm.bean.system.result.utils.v1.UpdateResultUtil;
import com.xinyirun.scm.bean.system.vo.common.export.ExportFieldItemVo;
import com.xinyirun.scm.bean.system.vo.common.export.ExportFieldVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictDataVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeExportVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeListResultVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeStatisticsVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.common.constant.DictConstant;
import com.xinyirun.scm.common.constant.SystemConstants;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.common.exception.system.UpdateErrorException;
import com.xinyirun.scm.common.utils.bean.BeanUtilsSupport;
import com.xinyirun.scm.common.utils.datasource.DataSourceHelper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictDataMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictTypeMapper;
import com.xinyirun.scm.core.formula.CalcSortResolver;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigMapper;
import com.xinyirun.scm.core.system.service.sys.config.dict.ISDictTypeService;
import com.xinyirun.scm.core.system.service.sys.platform.syscode.ISCodeService;
import com.xinyirun.scm.core.system.serviceimpl.base.v1.BaseServiceImpl;
import com.xinyirun.scm.core.system.serviceimpl.common.autocode.SDictDataAutoCodeServiceImpl;
import com.xinyirun.scm.core.system.utils.mybatis.PageUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * <p>
 * 字典类型表、字典主表 服务实现类
 * </p>
 *
 * @author zxh
 * @since 2019-08-23
 */
@Slf4j
@Service
public class SDictTypeServiceImpl extends BaseServiceImpl<SDictTypeMapper, SDictTypeEntity> implements ISDictTypeService {

    @Autowired
    private SDictTypeMapper mapper;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private RedisTemplate redisTemplate;

    @Autowired
    private STableColumnConfigMapper tableColumnConfigMapper;

    @Autowired
    private CalcSortResolver calcSortResolver;

    @Autowired
    private SDictDataMapper dictDataMapper;

    @Autowired
    private ISCodeService isCodeService;

    @Autowired
    private SDictDataAutoCodeServiceImpl sDictDataAutoCodeService;

    /**
     * 页面允许排序的字段。
     *
     * 排序参数会原样拼进排序子句，能排的只能是表头上有排序图标的字段：
     * 编码、名称、创建时间、更新时间，以及关联员工表带出的创建人、更新人姓名；
     * 其余字段（含启用状态、序号、操作）一律不参与排序，避免请求参数把任意内容带进排序语句。
     */
    private static final Set<String> SORTABLE_FIELDS = Set.of(
            "code", "name", "c_time", "u_time", "c_name", "u_name");

    /**
     * 自定义列排序依据允许的写法：普通标识符。
     *
     * 排序依据会拼进 order by，只放行字母、数字、下划线，
     * 既能用表里已有的字段，也能用查询里起的别名。
     */
    private static final Pattern SORT_FIELD_PATTERN = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");

    /**
     * 没有指定排序、也找不到可用的默认排序时使用的排序，按更新时间倒序。
     *
     * 更新时间反映最近一次维护，列表首屏先看最近改过的那几条
     */
    private static final String DEFAULT_SORT = "-u_time";

    /**
     * 兜底排序对应的字段名，即 DEFAULT_SORT 去掉负号，回传给页面画表头箭头时用
     */
    private static final String DEFAULT_SORT_FIELD = "u_time";

    /**
     * 字典类型维护页在页面表里的编码，列配置按它关联；导出字段清单只取这一页的列
     */
    private static final String PAGE_CODE = "P00000035";

    /**
     * 列配置里表示「数据列」的取值，其余取值（操作按钮列、页面自算列、分组父列）不参与导出
     */
    private static final String COLUMN_TYPE_DATA = "0";

    /**
     * 主表里由页面算出来、数据行本身没有对应属性的字段，判断能否导出时单独放行
     */
    private static final Set<String> CALCULATED_MAIN_FIELD_KEYS = Set.of("items", "status");

    /**
     * 把数据对象转成按字段名取值的 Map，判断字段清单里的列能否取到值、导出时按字段名取单元格都用它
     */
    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().build();

    /**
     * 字典类型数据行的字段名集合，用一个空对象取一次；
     * 列配置登记了、但这里没有的字段，说明后端取不到值，导出时置灰不可勾选
     */
    private static final Map<String, Object> DICT_TYPE_FIELD_VALUES =
        OBJECT_MAPPER.convertValue(new SDictTypeVo(), new TypeReference<Map<String, Object>>() {});

    /**
     * 获取列表，页面查询
     *
     * @param searchCondition 查询条件
     * @return 分页后的字典类型数据
     */
    @Override
    public SDictTypeListResultVo selectPage(SDictTypeVo searchCondition) {
        // 入参就是这个 VO，外部可以直接把 calcSortSql 绑进来（@JsonIgnore 只管序列化，拦不住请求参数绑定），
        // 所以入口先无条件置空，只允许下面自己编译出来的值写回去
        searchCondition.setCalcSortSql(null);
        // 分页条件
        Page<SDictTypeVo> pageCondition =
            new Page(searchCondition.getPageCondition().getCurrent(), searchCondition.getPageCondition().getSize());
        String calcSortSql = resolveCalcSortSql(searchCondition);
        // 本次实际生效的排序，随列表一起回传，页面据此画表头箭头
        String appliedName;
        String appliedDir;
        if (calcSortSql == null) {
            // 默认排序可能是普通字段，也可能是自定义列编译出来的公式，两者只能二选一
            SortResolution resolution = resolveSort(searchCondition.getPageCondition().getSort());
            if (resolution.calcSortSql() == null) {
                // 通过page进行排序，只接受白名单里的字段
                PageUtil.setSort(pageCondition, resolution.fieldSort());
            } else {
                searchCondition.setCalcSortSql(resolution.calcSortSql());
            }
            appliedName = resolution.name();
            appliedDir = resolution.dir();
        } else {
            // 计算列排序由 mapper 里的 order by 承担；分页插件这边不能再拼一次排序，否则同一条 SQL 会出现两个 order by
            searchCondition.setCalcSortSql(calcSortSql);
            // 页面直接按自定义列表头排序时，来源记成请求参数
            appliedName = searchCondition.getCalcColumn();
            appliedDir = calcSortSql.toLowerCase().contains(" desc") ? "desc" : "asc";
        }
        SDictTypeListResultVo result = new SDictTypeListResultVo();
        result.setDetail(mapper.selectPage(pageCondition, searchCondition));
        result.setSortName(appliedName);
        result.setSortDir(appliedDir);
        return result;
    }

    /**
     * 把前端传来的「计算列名:方向」编译成可以直接拼进 order by 的内容。
     *
     * <p>编译逻辑与其它列表页共用 {@link CalcSortResolver}，这里只负责带本页的页面编码与主表别名；
     * 任何一步不成立都返回 null（不排序、只打 warn），列表不能因为一个公式编不过就整页报错。
     *
     * @param searchCondition 列表查询条件，读 calcColumn 与 calcSort
     * @returns 形如 {@code (t.amount * 1.13) desc, t.id} 的排序内容；不排序时返回 null
     */
    private String resolveCalcSortSql(SDictTypeVo searchCondition) {
        return calcSortResolver.resolve(
            PAGE_CODE, searchCondition.getCalcColumn(), searchCondition.getCalcSort(), "t");
    }

    /**
     * 获取列表，查询所有数据
     *
     * @param searchCondition 查询条件
     * @return 字典类型数据
     */
    @Override
    public List<SDictTypeVo> select(SDictTypeVo searchCondition) {
        // 查询 数据
        List<SDictTypeVo> list = mapper.select(searchCondition);
        return list;
    }

    /**
     * 解析本次列表要用的排序，结果要么是普通字段排序，要么是自定义列编译出来的排序子句。
     *
     * 页面传了排序时，先按白名单认普通字段；不是白名单字段就当作自定义列的表头名，
     * 到当前员工的列设置里找同名自定义列，用它的排序依据编译成 SQL。
     * 页面没传排序时，取列设置里带方向的第一行：普通列按白名单校验，自定义列编译公式，
     * 都编译不出来才回到默认排序。
     *
     * @param sort 页面传来的排序内容
     * @return 普通字段排序或计算列排序，两者只会有一个有值
     */
    private SortResolution resolveSort(String sort) {
        if (sort != null && !sort.isBlank()) {
            String field = sort.startsWith("-") ? sort.substring(1) : sort;
            if (SORTABLE_FIELDS.contains(field)) {
                return SortResolution.byField(sort, field, sort.startsWith("-") ? "desc" : "asc", "request");
            }
            // 自定义列的表头名是后台生成的列名，库里没有这一列，改用它的排序依据
            String calcSortSql = resolveCalcSortSqlOfColumn(
                field, sort.startsWith("-") ? "desc" : "asc", listColumnConfigRows());
            String dir = sort.startsWith("-") ? "desc" : "asc";
            return calcSortSql == null
                ? SortResolution.byField(DEFAULT_SORT, DEFAULT_SORT_FIELD, "desc", "fallback")
                : SortResolution.byCalc(calcSortSql, field, dir, "request");
        }
        // 页面没指定排序时，按当前员工在本页列设置里选的默认排序取数；
        // 列设置里可能有多行，只有设了方向的那一行才算数
        for (STableColumnConfigVo row : listColumnConfigRows()) {
            String direction = row.getSort_dir();
            if (!"asc".equals(direction) && !"desc".equals(direction)) {
                continue;
            }
            // 列组本身不是一列，它的子列各自带自己的配置
            if (Integer.valueOf(1).equals(row.getIs_group())) {
                continue;
            }
            // 自定义复合列没有物理字段，按它的排序依据编译成 SQL
            if ("2".equals(row.getColumn_type())) {
                String calcSortSql = resolveCalcSortSqlOfRow(row, direction, listColumnConfigRows());
                if (calcSortSql != null) {
                    return SortResolution.byCalc(calcSortSql, row.getName(), direction, "default");
                }
                continue;
            }
            String field = row.getName();
            if (!SORTABLE_FIELDS.contains(field)) {
                continue;
            }
            return SortResolution.byField("desc".equals(direction) ? "-" + field : field, field, direction, "default");
        }
        return SortResolution.byField(DEFAULT_SORT, DEFAULT_SORT_FIELD, "desc", "fallback");
    }

    /**
     * 取当前员工在本页的列设置行，自定义列的编排（panel_json）只有带明细的查询才返回。
     *
     * @return 列设置行；取不到员工身份时返回空集合
     */
    private List<STableColumnConfigVo> listColumnConfigRows() {
        Long staffId = SecurityUtil.getStaff_id();
        if (staffId == null) {
            return List.of();
        }
        STableColumnConfigVo query = new STableColumnConfigVo();
        query.setPage_code(PAGE_CODE);
        List<STableColumnConfigVo> rows = tableColumnConfigMapper.listWithDetails(query, staffId);
        return rows == null ? List.of() : rows;
    }

    /**
     * 按列名找自定义列，把它的排序依据编译成排序子句。
     *
     * @param columnName 自定义列的表头名，库里没有这一列
     * @param direction  排序方向，只认 desc，其余按升序
     * @param rows       当前员工的列设置行
     * @return 排序子句；不是自定义列或编不出来时返回 null
     */
    private String resolveCalcSortSqlOfColumn(String columnName, String direction, List<STableColumnConfigVo> rows) {
        for (STableColumnConfigVo row : rows) {
            if (row == null || !columnName.equals(row.getName())) {
                continue;
            }
            if (!"2".equals(row.getColumn_type())) {
                continue;
            }
            return resolveCalcSortSqlOfRow(row, direction, rows);
        }
        return null;
    }

    /**
     * 把一条自定义列的排序依据编译成排序子句。
     *
     * 排序依据是这一列编排里声明的 sort.field：是本页普通字段就按该字段排序，是其定义过的计算列就下推成 SQL；都没有就不参与排序。
     *
     * @param row       列设置行
     * @param direction 排序方向，只认 desc，其余按升序
     * @param rows      当前员工的列设置行，用来确认排序依据是本页真实存在的列
     * @return 排序子句；编不出来时返回 null
     */
    private String resolveCalcSortSqlOfRow(STableColumnConfigVo row, String direction, List<STableColumnConfigVo> rows) {
        String sortField = readPanelSortField(row.getPanel_json());
        if (sortField == null) {
            return null;
        }
        String order = "desc".equals(direction) ? "desc" : "asc";
        // 排序依据是普通字段或查询别名时直接按它排序，不需要计算列定义；
        // 字段必须在白名单或本页列设置里出现过，否则编进 order by 会让整页报 Unknown column
        if (SORT_FIELD_PATTERN.matcher(sortField).matches() && isKnownColumn(sortField, rows)) {
            return sortField + " " + order + ", t.id";
        }
        return calcSortResolver.resolve(PAGE_CODE, row.getName(), sortField + ":" + direction, "t");
    }

    /**
     * 判断排序依据是不是本页真实存在的列，白名单之外只认列设置行里出现过的列名。
     *
     * @param field 排序依据字段名
     * @param rows  当前员工的列设置行
     * @return 存在时返回 true
     */
    private boolean isKnownColumn(String field, List<STableColumnConfigVo> rows) {
        if (SORTABLE_FIELDS.contains(field)) {
            return true;
        }
        for (STableColumnConfigVo row : rows) {
            if (row != null && field.equals(row.getName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从列编排里取排序依据字段。
     *
     * @param panelJson 列的编排 JSON，可能为空或结构不对
     * @return 排序依据字段名；没有声明时返回 null
     */
    private String readPanelSortField(String panelJson) {
        if (panelJson == null || panelJson.isBlank()) {
            return null;
        }
        try {
            JSONObject panel = JSON.parseObject(panelJson);
            JSONObject sort = panel == null ? null : panel.getJSONObject("sort");
            String field = sort == null ? null : sort.getString("field");
            return field == null || field.isBlank() ? null : field.trim();
        } catch (RuntimeException e) {
            log.warn("列编排解析失败，本次不按自定义列排序：{}", e.getMessage());
            return null;
        }
    }

    /**
     * 默认排序的解析结果：普通字段排序与自定义列排序只能二选一，同时带上回显用的列名、方向与来源。
     *
     * @param fieldSort   交给分页插件排序的字段，减号开头表示倒序
     * @param calcSortSql 交给 mapper 的分页排序子句
     * @param name        实际生效的排序字段名，前端据此画表头箭头
     * @param dir         排序方向，asc 或 desc
     * @param source      排序来源：request 页面传的、default 列设置里的、fallback 兜底
     */
    private record SortResolution(String fieldSort, String calcSortSql, String name, String dir, String source) {

        static SortResolution byField(String fieldSort, String name, String dir, String source) {
            return new SortResolution(fieldSort, null, name, dir, source);
        }

        static SortResolution byCalc(String calcSortSql, String name, String dir, String source) {
            return new SortResolution(null, calcSortSql, name, dir, source);
        }
    }

    /**
     * 统计总条数、正常使用条数、已停用条数
     *
     * @param searchCondition 查询条件，只使用编码与名称，不使用启用状态
     * @return 三个统计数字
     */
    @Override
    public SDictTypeStatisticsVo selectStatistics(SDictTypeVo searchCondition) {
        return mapper.selectStatistics(searchCondition);
    }

    /**
     * 获取列表，根据id查询所有数据
     *
     * @param searchCondition
     * @return
     */
    @Override
    public List<SDictTypeVo> selectIdsIn(List<SDictTypeVo> searchCondition) {
        // 查询 数据
        List<SDictTypeVo> list = mapper.selectIdsIn(searchCondition);
        return list;
    }

    /**
     * 批量导入逻辑
     *
     * @param entityList
     * @return
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_DICT_TYPE, allEntries=true)
    @Transactional(rollbackFor = Exception.class)
    @Override
    public boolean saveBatches(List<SDictTypeEntity> entityList) {
        return super.saveBatch(entityList, 500);
    }

    /**
     * 批量删除复原
     * @param searchCondition
     * @return
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_DICT_TYPE, allEntries=true)
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void deleteByIdsIn(List<SDictTypeVo> searchCondition) {
        List<SDictTypeVo> list = mapper.selectIdsIn(searchCondition);
        list.forEach(
            bean -> {
                bean.setIs_del(!bean.getIs_del());
            }
        );
        List<SDictTypeEntity> entities = BeanUtilsSupport.copyProperties(list, SDictTypeEntity.class);
        saveOrUpdateBatch(entities, 500);
    }

    /**
     * 新增字典类型，并逐行写入页面提交的键值明细
     *
     * @param vo 字典类型与键值明细
     * @return 影响行数
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_DICT_TYPE, 
                key = "T(com.xinyirun.scm.common.utils.datasource.DataSourceHelper).getCurrentDataSourceName() + '::' + #vo.code")
    @Transactional(rollbackFor = Exception.class)
    @Override
    public InsertResultAo<Integer> insert(SDictTypeVo vo) {
        // 插入前check，新增没有自身id可排除
        CheckResultAo cr = checkLogic(vo.getCode(), null);
        if (!cr.isSuccess()) {
            throw new BusinessException(cr.getMessage());
        }
        SDictTypeEntity entity = (SDictTypeEntity) BeanUtilsSupport.copyProperties(vo, SDictTypeEntity.class);
        entity.setId(null);
        entity.setIs_del(vo.getIs_del() == null ? Boolean.FALSE : vo.getIs_del());
        // 插入逻辑保存
        int rows = mapper.insert(entity);
        writeDictTypeCodeIntoCodeTable(entity.getCode());
        // 主键由数据库自增回填，子表按这个 id 挂上去
        saveItems(entity.getId(), entity.getCode(), vo.getDictDataList());
        vo.setId(entity.getId());
        return InsertResultUtil.OK(rows);
    }

    /**
     * 修改字典类型，并逐行写入页面提交的键值明细
     *
     * @param vo 字典类型与键值明细，必须带 id 与 dbversion
     * @return 影响行数
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_DICT_TYPE, 
                key = "T(com.xinyirun.scm.common.utils.datasource.DataSourceHelper).getCurrentDataSourceName() + '::' + #vo.code")
    @Transactional(rollbackFor = Exception.class)
    @Override
    public UpdateResultAo<Integer> update(SDictTypeVo vo) {
        if (vo.getId() == null) {
            throw new BusinessException("缺少字典类型id，无法修改。");
        }
        // 编码锁定为不可修改：库里历史遗留的重复编码仍能改名称与键值；编码是缓存键的一部分，改了旧缓存没人清
        SDictTypeVo db = selectByCode(vo.getCode(), null).stream()
                .filter(item -> vo.getId().equals(item.getId()))
                .findFirst()
                .orElse(null);
        if (db == null) {
            throw new BusinessException("字典类型不存在或编码已变更，请刷新后重试。");
        }
        SDictTypeEntity entity = (SDictTypeEntity) BeanUtilsSupport.copyProperties(vo, SDictTypeEntity.class);
        // 更新逻辑保存
        int rows = mapper.updateById(entity);
        if (rows == 0) {
            throw new UpdateErrorException("保存的数据已经被修改，请查询后重新编辑更新。");
        }
        saveItems(entity.getId(), db.getCode(), vo.getDictDataList());
        return UpdateResultUtil.OK(rows);
    }

    /**
     * 把字典类型编码写进编码管理表里字典类型那一行
     *
     * 编码管理表的 code 一列存最新单号，这里复用那一行，方便在编码管理页面直接看到；
     * 那一行必须在脚本里先建好，没有就说明环境没初始化，直接报错让用户去配。
     */
    private void writeDictTypeCodeIntoCodeTable(String dictTypeCode) {
        List<SCodeEntity> rows = isCodeService.selectByType(DictConstant.DICT_SYS_CODE_TYPE_S_DICT_TYPE, null);
        if (rows == null || rows.isEmpty()) {
            throw new BusinessException("编码管理里没有字典类型的编码规则，请先在编码管理新增 s_dict_type 一行。");
        }
        // 编码管理表按 type 唯一，字典类型只有一行，取第一条即可
        SCodeEntity row = rows.get(0);
        row.setCode(dictTypeCode);
        isCodeService.updateById(row);
    }

    /**
     * 逐行写键值明细：有 id 的行走更新，无 id 的行走新增；新增行按编码规则取号写入 code；
     * 更新行沿用库里已有单号；不物理删除，停用由 is_del 表达
     *
     * @param typeId 字典类型 id
     * @param typeCode 字典类型编码，写进子表的 dict_type_code 列
     * @param items 页面提交的键值明细，顺序即排序号
     */
    private void saveItems(Long typeId, String typeCode, List<SDictDataVo> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            SDictDataVo item = items.get(i);
            SDictDataEntity entity = (SDictDataEntity) BeanUtilsSupport.copyProperties(item, SDictDataEntity.class);
            // 后面新增与更新两个分支都要用这一行，所以放在 if 之前
            SDictDataVo exists = entity.getId() == null ? null : dictDataMapper.selectId(entity.getId());
            // 页面提交的行号要么在本字典下取得到，要么已经被删掉或换到别的字典，两种都让页面刷新
            if (entity.getId() != null && (exists == null || !typeId.equals(exists.getDict_type_id()))) {
                throw new BusinessException("键值明细与当前字典类型不匹配，请刷新后重试。");
            }
            // 同类型下键不能重复；停用的行也占位，所以查重不过滤 is_del
            List<SDictDataEntity> same = dictDataMapper.selectByDictValue(entity.getDict_value(), typeId, entity.getId());
            if (!same.isEmpty()) {
                throw new BusinessException("键值「" + entity.getDict_value() + "」重复。");
            }
            String itemCode;
            if (exists == null) {
                // 新增行取号；取号失败会抛异常，整笔回滚
                SCodeEntity generated = sDictDataAutoCodeService.autoCode();
                // 取号服务正常情况下取不到号会抛异常，这里防的是它哪天改成返回 null
                if (generated == null || generated.getCode() == null) {
                    throw new BusinessException("键值编码取号失败，请先在编码管理维护 s_dict_data 一行。");
                }
                itemCode = generated.getCode();
            } else {
                // 更新行不取新号，沿用库里已有单号
                itemCode = exists.getCode();
            }
            entity.setDict_type_id(typeId);
            entity.setDict_type_code(typeCode);
            entity.setCode(itemCode);
            entity.setSort(i + 1);
            if (entity.getIs_del() == null) {
                entity.setIs_del(Boolean.FALSE);
            }
            if (entity.getId() == null) {
                dictDataMapper.insert(entity);
            } else {
                // 行被别处改过时 dbversion 对不上，updateById 返回 0；不能当成功，否则这次改动静默丢掉
                int rows = dictDataMapper.updateById(entity);
                if (rows == 0) {
                    throw new UpdateErrorException("键值「" + entity.getDict_value() + "」已被修改，请刷新后重新编辑。");
                }
            }
        }
    }

    /**
     * 获取列表，查询所有数据
     *
     * @param code
     * @return
     */
    @Override
    public List<SDictTypeVo> selectByCode(String code, Long selfId) {
        // 查询 数据
        List<SDictTypeVo> list = mapper.selectByCode(code, selfId);
        return list;
    }

    /**
     * 为excel做的check，仅仅是为了尝试是否能够反射调用
     * @param vo
     * @return
     */
    @Override
    public Boolean testCheck(SDictTypeEntity vo) {
        return true;
    }

    /**
     * 部分 导出
     *
     * @param searchConditionList
     * @return
     */
    @Override
    public List<SDictTypeExportVo> selectListExport(List<SDictTypeVo> searchConditionList) {
        return mapper.selectListExport(searchConditionList);
    }

    /**
     * 全部导出
     *
     * @param searchCondition
     * @return
     */
    @Override
    public List<SDictTypeExportVo> selectAllExport(SDictTypeVo searchCondition) {
        return mapper.selectAllExport(searchCondition);
    }

    /**
     * 按查询条件取导出用的主表数据
     *
     * @param searchCondition 查询条件
     * @return 字典类型数据，每行带出未删除的键值条数
     */
    @Override
    public List<SDictTypeVo> selectForExport(SDictTypeVo searchCondition) {
        return mapper.selectForExport(searchCondition);
    }

    /**
     * 查询字典类型当前已经进缓存的编码。
     *
     * 一个缓存项在存储里的键由三段组成：缓存名、当前租户的数据源名、字典类型编码。
     * 这里按前两段做前缀扫描，用游标分批取，不一次把整个库的键都取上来；
     * 取到后只留下编码那一段，页面拿到这些编码逐行比对，就知道哪一行已经有缓存。
     *
     * @return 已经进缓存的字典类型编码
     */
    @Override
    public List<String> selectCachedCodes() {
        String prefix = SystemConstants.CACHE_PC.CACHE_DICT_TYPE + "::"
            + DataSourceHelper.getCurrentDataSourceName() + "::";
        ScanOptions options = ScanOptions.scanOptions().match(prefix + "*").count(1000).build();
        List<String> codes = new ArrayList<>();
        redisTemplate.execute((RedisCallback<Object>) connection -> {
            try (Cursor<byte[]> cursor = connection.keyCommands().scan(options)) {
                while (cursor.hasNext()) {
                    String key = new String(cursor.next(), StandardCharsets.UTF_8);
                    codes.add(key.substring(prefix.length()));
                }
            }
            return null;
        });
        return codes;
    }

    /**
     * 清空字典类型缓存
     *
     * 新增、修改、删除字典本身都会清缓存，这个方法给页面上的手工清理入口使用，
     * 例如缓存与库里的数据对不上时，由操作人主动清一次。
     *
     * @return 是否清理成功，缓存不存在时返回否
     */
    @Override
    public boolean refreshCache() {
        Cache cache = cacheManager.getCache(SystemConstants.CACHE_PC.CACHE_DICT_TYPE);
        if (cache == null) {
            return false;
        }
        cache.clear();
        return true;
    }

    /**
     * 清除单个字典类型的缓存项
     *
     * 键的拼法与读取端的 @Cacheable、写入端的 @CacheEvict 保持一致，
     * 租户用当前数据源名区分，所以只会命中本租户的这一条字典。
     *
     * @param code 字典类型编码
     * @return 是否执行了清除
     */
    @Override
    public boolean evictCache(String code) {
        Cache cache = cacheManager.getCache(SystemConstants.CACHE_PC.CACHE_DICT_TYPE);
        if (cache == null) {
            return false;
        }
        cache.evict(DataSourceHelper.getCurrentDataSourceName() + "::" + code);
        return true;
    }

    /**
     * 取导出弹窗用的字段清单
     *
     * @return 主表与明细两组字段
     */
    @Override
    public ExportFieldVo exportFields() {
        ExportFieldVo fields = new ExportFieldVo();
        fields.setMainFields(selectMainExportFields());
        fields.setItemFields(selectItemExportFields());
        return fields;
    }

    /**
     * 主表字段取页面列配置里的数据列
     *
     * 列设置按人保存，这里取当前员工本人的配置；
     * 查询时不给 is_enable 赋值，列配置会返回全部列，隐藏列也一并带出来，由页面画删除线；
     * 再按数据列、非分组父列、未删除筛一遍，顺序沿用列配置的排序。
     *
     * @return 主表可选字段，当前员工还没保存过列设置时为空
     */
    private List<ExportFieldItemVo> selectMainExportFields() {
        STableColumnConfigVo condition = new STableColumnConfigVo();
        condition.setPage_code(PAGE_CODE);
        List<STableColumnConfigVo> columns = tableColumnConfigMapper.list(condition, SecurityUtil.getStaff_id());
        List<ExportFieldItemVo> fields = new ArrayList<>();
        for (STableColumnConfigVo column : columns) {
            if (Boolean.TRUE.equals(column.getIs_delete())
                || Integer.valueOf(1).equals(column.getIs_group())
                || !COLUMN_TYPE_DATA.equals(column.getColumn_type())) {
                continue;
            }
            ExportFieldItemVo field = new ExportFieldItemVo(column.getName(), column.getLabel());
            field.setSort(column.getSort());
            // 列配置里停用的列在页面上不显示，导出时也不包含
            field.setHidden(Boolean.FALSE.equals(column.getIs_enable()));
            field.setExportable(isExportable(column.getName()));
            fields.add(field);
        }
        return fields;
    }

    /**
     * 明细字段取明细表自身的列定义
     *
     * 明细表不登记在列配置里，表头用列注释；更新时间这列的注释是空的，固定用中文表头，
     * 其余注释为空时按列名显示，保证页面上每一项都有可读的名字。
     *
     * @return 明细可选字段
     */
    private List<ExportFieldItemVo> selectItemExportFields() {
        List<ExportFieldItemVo> fields = new ArrayList<>();
        for (SDictDataVo column : dictDataMapper.selectTableColumns()) {
            String key = column.getColumn_name();
            String label = column.getColumn_comment();
            if ("u_time".equals(key)) {
                label = "更新时间";
            } else if (label == null || label.isBlank()) {
                label = key;
            }
            fields.add(new ExportFieldItemVo(key, label));
        }
        return fields;
    }

    /**
     * 这一列能不能从数据行取到值
     *
     * 数据行里有同名字段就能取到；键值预览与启用状态是页面算出来的两列，按可导出处理。
     *
     * @param key 字段名
     * @return 能否取到值
     */
    private boolean isExportable(String key) {
        return DICT_TYPE_FIELD_VALUES.containsKey(key) || CALCULATED_MAIN_FIELD_KEYS.contains(key);
    }

    /**
     * check逻辑
     * @return
     */
    public CheckResultAo checkLogic(String _code, Long selfId){
        // code查重，新增时库里有一条同编码记录即为重复
        List<SDictTypeVo> list = selectByCode(_code, selfId);
        if(list.size() > 0){
            return CheckResultUtil.NG("字典类型出现重复", list);
        }

        return CheckResultUtil.OK();
    }
}
