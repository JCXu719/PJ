package com.campus.d.rbac.service;

import com.campus.d.rbac.dto.DepartmentResponse;
import com.campus.d.rbac.mapper.DepartmentMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DepartmentService {

    private final DepartmentMapper departmentMapper;

    public DepartmentService(DepartmentMapper departmentMapper) {
        this.departmentMapper = departmentMapper;
    }

    @Transactional(readOnly = true)
    public List<DepartmentResponse> list() {
        return departmentMapper.findAll().stream()
                .map(department -> new DepartmentResponse(
                        department.getId(), department.getDepartmentCode(), department.getDepartmentName()))
                .toList();
    }
}
