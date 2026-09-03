package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.AccountEntryResponse;
import com.example.restaurant_backend.entity.AccountEntry;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.repository.AccountEntryRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * 账目查询服务（第4天文档 §6.3）：收入账目的只读查询。
 * 收入账目由结账事务写入（OrderService.checkout），本服务不提供新增/删除接口——
 * 账目是财务凭证，只能由结账流程产生，不能让前端借查询接口任意增删。
 * 订单号不在账目表中冗余存储，因此"按订单号筛选"要先按 orderNo 查出 orderId。
 */
@Service
public class AccountService {

    private final AccountEntryRepository accountEntryRepository;
    private final SalesOrderRepository salesOrderRepository;

    /**
     * 构造方法注入 Repository（与其他 Service 同风格）。
     */
    public AccountService(AccountEntryRepository accountEntryRepository,
                          SalesOrderRepository salesOrderRepository) {
        this.accountEntryRepository = accountEntryRepository;
        this.salesOrderRepository = salesOrderRepository;
    }

    /**
     * 收入账目条件查询（第4天文档 §4.3）：
     * 1. businessDate 可选：按营业日期精确筛选；
     * 2. orderNo 可选：先转成 orderId 再查账目；订单号不存在时返回空列表，
     *    而不是 404——列表查询的语义是"筛选后没有结果"，不是资源不存在；
     * 3. 结果按入账时间倒序。
     * 说明：orderNo 做了 trim 后匹配，避免前端多打空格导致查不到；
     * 空白字符串视为不筛选（与"省略参数"等价）。
     */
    @Transactional(readOnly = true)
    public List<AccountEntryResponse> listEntries(LocalDate businessDate, String orderNo) {
        Long orderId = null;
        if (orderNo != null && !orderNo.isBlank()) {
            // 注意：订单号查不到时直接返回空列表，而不是把 orderId 置为 null——
            // 查询方法的语义是"orderId 为 null 表示不筛选"，若这里置 null 会把"筛选无结果"变成"返回全部"。
            Optional<SalesOrder> order = salesOrderRepository.findByOrderNo(orderNo.trim());
            if (order.isEmpty()) {
                return List.of();
            }
            orderId = order.get().getId();
        }
        return accountEntryRepository.search(businessDate, orderId).stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * 把账目实体组装成响应 DTO：按 orderId 追溯并补订单号。
     * 订单表与账目表在"结账事务"里同时写入，正常情况订单一定存在；
     * 这里做防御性 null 处理，避免单个脏数据让整组查询失败。
     */
    private AccountEntryResponse toResponse(AccountEntry entry) {
        String orderNo = salesOrderRepository.findById(entry.getOrderId())
                .map(SalesOrder::getOrderNo)
                .orElse(null);
        return new AccountEntryResponse(
                entry.getId(),
                entry.getOrderId(),
                orderNo,
                entry.getBusinessDate(),
                entry.getEntryType(),
                entry.getAmount(),
                entry.getCreatedAt()
        );
    }
}
