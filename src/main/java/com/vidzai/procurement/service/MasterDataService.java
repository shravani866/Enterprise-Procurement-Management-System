package com.vidzai.procurement.service;

import com.vidzai.procurement.dto.ApprovalRuleRequest;
import com.vidzai.procurement.dto.ApprovalRuleResponse;
import com.vidzai.procurement.dto.CategoryRequest;
import com.vidzai.procurement.dto.CategoryResponse;
import com.vidzai.procurement.dto.DepartmentRequest;
import com.vidzai.procurement.dto.DepartmentResponse;
import com.vidzai.procurement.entity.ApprovalRule;
import com.vidzai.procurement.entity.Department;
import com.vidzai.procurement.entity.ProcurementCategory;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.mapper.MasterDataMapper;
import com.vidzai.procurement.repository.ApprovalRuleRepository;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.PurchaseRequisitionRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages procurement master data: departments (with budget tracking),
 * procurement categories, and configurable approval hierarchy rules.
 */
@Service
public class MasterDataService {

    private final DepartmentRepository departmentRepository;
    private final ProcurementCategoryRepository categoryRepository;
    private final ApprovalRuleRepository approvalRuleRepository;
    private final PurchaseRequisitionRepository requisitionRepository;
    private final MasterDataMapper masterDataMapper;
    private final AuditLogService auditLogService;
    private final CurrentUserService currentUserService;

    public MasterDataService(
            DepartmentRepository departmentRepository,
            ProcurementCategoryRepository categoryRepository,
            ApprovalRuleRepository approvalRuleRepository,
            PurchaseRequisitionRepository requisitionRepository,
            MasterDataMapper masterDataMapper,
            AuditLogService auditLogService,
            CurrentUserService currentUserService
    ) {
        this.departmentRepository = departmentRepository;
        this.categoryRepository = categoryRepository;
        this.approvalRuleRepository = approvalRuleRepository;
        this.requisitionRepository = requisitionRepository;
        this.masterDataMapper = masterDataMapper;
        this.auditLogService = auditLogService;
        this.currentUserService = currentUserService;
    }

    // ---- Departments ----

    /**
     * Lists all departments along with committed and remaining budget calculations.
     *
     * @return list of {@link DepartmentResponse}
     */
    @Transactional(readOnly = true)
    public List<DepartmentResponse> listDepartments() {
        return departmentRepository.findAllByOrderByNameAsc().stream()
                .map(dept -> {
                    BigDecimal committed = requisitionRepository.sumCommittedSpendByDepartment(dept.getId(), null);
                    return masterDataMapper.toDepartmentResponse(dept, committed);
                })
                .toList();
    }

    /**
     * Creates a new department.
     *
     * @param request       validated department payload
     * @param actorUsername acting username (nullable)
     * @return created {@link DepartmentResponse}
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public DepartmentResponse createDepartment(DepartmentRequest request, String actorUsername) {
        String code = request.code().trim().toUpperCase();
        String name = request.name().trim();
        if (departmentRepository.existsByCode(code)) {
            throw new BusinessRuleException("Department code already exists: " + code);
        }
        if (departmentRepository.existsByName(name)) {
            throw new BusinessRuleException("Department name already exists: " + name);
        }

        Department dept = new Department();
        dept.setCode(code);
        dept.setName(name);
        dept.setCostCenter(request.costCenter().trim().toUpperCase());
        dept.setAnnualBudget(request.annualBudget());
        dept.setActive(request.active());

        Department saved = departmentRepository.save(dept);
        User actor = currentUserService.resolveActor(actorUsername, "admin");
        auditLogService.record("DEPARTMENT", saved.getId(), AuditAction.CREATE, actor,
                "Created department " + saved.getCode() + " with budget " + saved.getAnnualBudget());
        return masterDataMapper.toDepartmentResponse(saved, BigDecimal.ZERO);
    }

    /**
     * Updates an existing department's details and annual budget.
     *
     * @param id            department primary key
     * @param request       validated department payload
     * @param actorUsername acting username (nullable)
     * @return updated {@link DepartmentResponse}
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public DepartmentResponse updateDepartment(Long id, DepartmentRequest request, String actorUsername) {
        Department dept = departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found with id: " + id));
        String code = request.code().trim().toUpperCase();
        String name = request.name().trim();
        if (!dept.getCode().equals(code) && departmentRepository.existsByCode(code)) {
            throw new BusinessRuleException("Department code already exists: " + code);
        }
        if (!dept.getName().equals(name) && departmentRepository.existsByName(name)) {
            throw new BusinessRuleException("Department name already exists: " + name);
        }

        dept.setCode(code);
        dept.setName(name);
        dept.setCostCenter(request.costCenter().trim().toUpperCase());
        dept.setAnnualBudget(request.annualBudget());
        dept.setActive(request.active());

        Department saved = departmentRepository.save(dept);
        User actor = currentUserService.resolveActor(actorUsername, "admin");
        auditLogService.record("DEPARTMENT", saved.getId(), AuditAction.UPDATE, actor,
                "Updated department " + saved.getCode());
        BigDecimal committed = requisitionRepository.sumCommittedSpendByDepartment(saved.getId(), null);
        return masterDataMapper.toDepartmentResponse(saved, committed);
    }

    // ---- Procurement Categories ----

    /**
     * Lists all procurement categories.
     *
     * @return list of {@link CategoryResponse}
     */
    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories() {
        return categoryRepository.findAllByOrderByNameAsc().stream()
                .map(masterDataMapper::toCategoryResponse)
                .toList();
    }

    /**
     * Creates a new procurement category.
     *
     * @param request       validated category payload
     * @param actorUsername acting username (nullable)
     * @return created {@link CategoryResponse}
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public CategoryResponse createCategory(CategoryRequest request, String actorUsername) {
        String code = request.code().trim().toUpperCase();
        String name = request.name().trim();
        if (categoryRepository.existsByCode(code)) {
            throw new BusinessRuleException("Category code already exists: " + code);
        }
        if (categoryRepository.existsByName(name)) {
            throw new BusinessRuleException("Category name already exists: " + name);
        }

        ProcurementCategory category = new ProcurementCategory();
        category.setCode(code);
        category.setName(name);
        category.setDescription(request.description());
        category.setActive(request.active());
        if (request.parentCategoryId() != null) {
            ProcurementCategory parent = categoryRepository.findById(request.parentCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Parent category not found with id: " + request.parentCategoryId()));
            category.setParentCategory(parent);
        }

        ProcurementCategory saved = categoryRepository.save(category);
        User actor = currentUserService.resolveActor(actorUsername, "admin");
        auditLogService.record("PROCUREMENT_CATEGORY", saved.getId(), AuditAction.CREATE, actor,
                "Created category " + saved.getCode());
        return masterDataMapper.toCategoryResponse(saved);
    }

    /**
     * Toggles active status on a procurement category.
     *
     * @param id            category primary key
     * @param active        desired active flag
     * @param actorUsername acting username (nullable)
     * @return updated {@link CategoryResponse}
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public CategoryResponse setCategoryActive(Long id, boolean active, String actorUsername) {
        ProcurementCategory category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        category.setActive(active);
        ProcurementCategory saved = categoryRepository.save(category);
        User actor = currentUserService.resolveActor(actorUsername, "admin");
        auditLogService.record("PROCUREMENT_CATEGORY", saved.getId(), AuditAction.UPDATE, actor,
                "Category " + saved.getCode() + " active=" + active);
        return masterDataMapper.toCategoryResponse(saved);
    }

    // ---- Approval Rules / Hierarchy ----

    /**
     * Lists all configured approval hierarchy rules ordered by level.
     *
     * @return list of {@link ApprovalRuleResponse}
     */
    @Transactional(readOnly = true)
    public List<ApprovalRuleResponse> listApprovalRules() {
        return approvalRuleRepository.findAllByOrderByLevelOrderAscIdAsc().stream()
                .map(masterDataMapper::toApprovalRuleResponse)
                .toList();
    }

    /**
     * Creates a configurable multi-level approval rule.
     *
     * @param request       validated approval rule payload
     * @param actorUsername acting username (nullable)
     * @return created {@link ApprovalRuleResponse}
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public ApprovalRuleResponse createApprovalRule(ApprovalRuleRequest request, String actorUsername) {
        if (request.maxAmount() != null && request.maxAmount().compareTo(request.minAmount()) < 0) {
            throw new BusinessRuleException("maxAmount must be greater than or equal to minAmount");
        }

        ApprovalRule rule = new ApprovalRule();
        applyRuleFields(rule, request);
        ApprovalRule saved = approvalRuleRepository.save(rule);

        User actor = currentUserService.resolveActor(actorUsername, "admin");
        auditLogService.record("APPROVAL_RULE", saved.getId(), AuditAction.CREATE, actor,
                "Created approval rule '" + saved.getName() + "' level=" + saved.getLevelOrder());
        return masterDataMapper.toApprovalRuleResponse(saved);
    }

    /**
     * Updates an existing approval rule.
     *
     * @param id            approval rule primary key
     * @param request       validated approval rule payload
     * @param actorUsername acting username (nullable)
     * @return updated {@link ApprovalRuleResponse}
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public ApprovalRuleResponse updateApprovalRule(Long id, ApprovalRuleRequest request, String actorUsername) {
        ApprovalRule rule = approvalRuleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Approval rule not found with id: " + id));
        if (request.maxAmount() != null && request.maxAmount().compareTo(request.minAmount()) < 0) {
            throw new BusinessRuleException("maxAmount must be greater than or equal to minAmount");
        }

        applyRuleFields(rule, request);
        ApprovalRule saved = approvalRuleRepository.save(rule);

        User actor = currentUserService.resolveActor(actorUsername, "admin");
        auditLogService.record("APPROVAL_RULE", saved.getId(), AuditAction.UPDATE, actor,
                "Updated approval rule '" + saved.getName() + "'");
        return masterDataMapper.toApprovalRuleResponse(saved);
    }

    /**
     * Toggles whether an approval rule is active.
     *
     * @param id            approval rule primary key
     * @param active        desired active state
     * @param actorUsername acting username (nullable)
     * @return updated {@link ApprovalRuleResponse}
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public ApprovalRuleResponse setApprovalRuleActive(Long id, boolean active, String actorUsername) {
        ApprovalRule rule = approvalRuleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Approval rule not found with id: " + id));
        rule.setActive(active);
        ApprovalRule saved = approvalRuleRepository.save(rule);
        User actor = currentUserService.resolveActor(actorUsername, "admin");
        auditLogService.record("APPROVAL_RULE", saved.getId(), AuditAction.UPDATE, actor,
                "Approval rule '" + saved.getName() + "' active=" + active);
        return masterDataMapper.toApprovalRuleResponse(saved);
    }

    private void applyRuleFields(ApprovalRule rule, ApprovalRuleRequest request) {
        rule.setName(request.name().trim());
        rule.setMinAmount(request.minAmount());
        rule.setMaxAmount(request.maxAmount());
        rule.setLevelOrder(request.levelOrder());
        rule.setApproverRole(request.approverRole());
        rule.setEscalationRole(request.escalationRole());
        rule.setSlaHours(request.slaHours());
        rule.setActive(request.active());

        if (request.departmentId() != null) {
            Department dept = departmentRepository.findById(request.departmentId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Department not found with id: " + request.departmentId()));
            rule.setDepartment(dept);
        } else {
            rule.setDepartment(null);
        }

        if (request.categoryId() != null) {
            ProcurementCategory cat = categoryRepository.findById(request.categoryId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Category not found with id: " + request.categoryId()));
            rule.setCategory(cat);
        } else {
            rule.setCategory(null);
        }
    }
}
