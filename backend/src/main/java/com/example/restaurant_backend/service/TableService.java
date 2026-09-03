package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.TableRequest;
import com.example.restaurant_backend.dto.TableResponse;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.entity.TableStatus;
import com.example.restaurant_backend.exception.ResourceNotFoundException;
import com.example.restaurant_backend.repository.DiningTableRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 桌台管理服务（追加开发 §7）：
 * 1. 管理员新增/编辑/启停桌台；桌号唯一、容量/区域校验（注解+重名检查）；
 * 2. 停用保护：DINING 或存在 OPEN 订单的桌台不能被停用——停用一张正在使用的桌
 *    会让收银端消失，但订单还挂在上面，历史与对账都失去意义；
 * 3. 查询过滤：收银员只能看到启用桌台（后端强制，不是前端隐藏）；
 *    管理员带 includeDisabled=true 才返回全部，用于维护界面；
 * 4. 状态（IDLE/DINING）只能由开台/结账/作废流程改变，本服务不改状态；
 * 5. 不提供 DELETE：桌台一旦被历史订单引用，物理删除会让历史订单失去含义
 *    （启用/停用即"保留但不用"）。
 */
@Service
public class TableService {

    /** 旧数据为空时的默认区域（与添加字段前所有桌台语义一致）。 */
    private static final String DEFAULT_AREA = "大厅";

    private final DiningTableRepository diningTableRepository;
    /** 判断"某桌是否还有未结账订单"用于停用保护。 */
    private final SalesOrderRepository salesOrderRepository;

    /**
     * 构造方法注入依赖。
     */
    public TableService(DiningTableRepository diningTableRepository,
                        SalesOrderRepository salesOrderRepository) {
        this.diningTableRepository = diningTableRepository;
        this.salesOrderRepository = salesOrderRepository;
    }

    /**
     * 查询桌台（追加开发 §7.2）：
     * - isAdmin=false（收银员）：无论传入什么，只返回启用桌台；
     * - isAdmin=true 且 includeDisabled=false：只返回启用桌台（默认视图）；
     * - isAdmin=true 且 includeDisabled=true：返回全部（含停用），供管理页维护。
     * 排序：按区域、桌号升序（稳定展示）。
     */
    @Transactional(readOnly = true)
    public List<TableResponse> listTables(boolean includeDisabled, boolean isAdmin) {
        return diningTableRepository.findAllByOrderByAreaAscTableNoAsc().stream()
                .filter(table -> isAdmin && includeDisabled || isEnabled(table))
                .map(this::toResponse)
                .toList();
    }

    /**
     * 新增桌台（仅 ADMIN）：
     * 1. 桌号去除首尾空格后必填且唯一（重复直接 400，避免落到数据库唯一约束）；
     * 2. 容量/区域由注解校验；
     * 3. enabled 不传按 true（启用）处理；
     * 4. 状态固定 IDLE——新桌没有就餐流程，不能也无法通过请求设置状态。
     */
    @Transactional
    public TableResponse createTable(TableRequest request) {
        String tableNo = request.tableNo().trim();
        checkTableNoUnique(tableNo, null);

        DiningTable table = new DiningTable();
        table.setTableNo(tableNo);
        table.setCapacity(request.capacity());
        table.setArea(request.area().trim());
        table.setEnabled(request.enabled() == null || request.enabled());
        table.setStatus(TableStatus.IDLE);
        return toResponse(diningTableRepository.save(table));
    }

    /**
     * 编辑桌台（仅 ADMIN）：
     * 1. 桌台必须存在（404）；桌号唯一（排除自身）；
     * 2. 不允许改状态（请求无 status 字段）；容量/区域/启用标记可改；
     * 3. 停用保护：enabled 变为 false 时，若该桌 DINING 或存在 OPEN 订单则拒绝——
     *    正在就餐的桌停用会造成"收银端看不见但订单还在"的错位。
     * 并发说明：先对餐桌行加悲观锁（与开台/整单提交同一把锁），
     *   防止"管理员停用空闲桌"与"收银员向该桌提交订单"并发时彼此都读到旧状态，
     *   最终形成"已停用却仍有 OPEN 订单"的不一致（审计 #1）。
     */
    @Transactional
    public TableResponse updateTable(Long id, TableRequest request) {
        DiningTable table = diningTableRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("餐桌不存在：" + id));
        String tableNo = request.tableNo().trim();
        checkTableNoUnique(tableNo, id);

        boolean wantDisabled = Boolean.FALSE.equals(request.enabled());
        if (wantDisabled && isTableInUse(table)) {
            throw new IllegalArgumentException("餐桌 " + table.getTableNo() + " 正在使用中，不能停用");
        }

        table.setTableNo(tableNo);
        table.setCapacity(request.capacity());
        table.setArea(request.area().trim());
        // enabled 不传表示为"改为启用"；显式 false 且通过停用保护才落 false
        table.setEnabled(!wantDisabled);
        return toResponse(diningTableRepository.save(table));
    }

    /**
     * 停用保护判断：桌台正在 DINING，或者存在未结账（OPEN）订单。
     * 注意：状态与订单都要查——状态可能因历史数据不一致（第二天遗留问题已由启动修复兜底），
     * 但订单是权威来源，只要还有 OPEN 订单就不能停用。
     */
    private boolean isTableInUse(DiningTable table) {
        if (table.getStatus() == TableStatus.DINING) {
            return true;
        }
        return salesOrderRepository.findByTableIdAndStatus(table.getId(), OrderStatus.OPEN).isPresent();
    }

    /**
     * 桌号唯一检查：编辑时排除自身（允许保留自己的桌号）。
     * 数据库唯一约束作为最后兜底（重复的并发请求转成 409）。
     */
    private void checkTableNoUnique(String tableNo, Long excludeId) {
        boolean duplicated = excludeId == null
                ? diningTableRepository.existsByTableNo(tableNo)
                : diningTableRepository.existsByTableNoAndIdNot(tableNo, excludeId);
        if (duplicated) {
            throw new IllegalArgumentException("桌号 " + tableNo + " 已存在，请换一个桌号");
        }
    }

    /**
     * 是否启用：只有显式 false 才是停用；null（旧数据）视为启用，
     * 避免历史桌台升级后全部变成"停用、无法开台"。
     */
    private boolean isEnabled(DiningTable table) {
        return !Boolean.FALSE.equals(table.getEnabled());
    }

    /**
     * 实体转 DTO：area/enabled 为空时补默认值（旧数据兼容，见 TableResponse 注释）。
     */
    private TableResponse toResponse(DiningTable table) {
        String area = table.getArea() == null || table.getArea().isBlank() ? DEFAULT_AREA : table.getArea();
        return new TableResponse(
                table.getId(),
                table.getTableNo(),
                table.getCapacity(),
                area,
                isEnabled(table),
                table.getStatus()
        );
    }
}
