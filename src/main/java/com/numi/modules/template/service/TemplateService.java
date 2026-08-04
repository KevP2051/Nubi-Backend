package com.numi.modules.template.service;

import com.numi.modules.template.dto.ApplyTemplateRequest;
import com.numi.modules.template.dto.ApplyTemplateResponse;
import com.numi.modules.template.dto.CreateTemplateRequest;
import com.numi.modules.template.dto.TemplateItemRequest;
import com.numi.modules.template.entity.Template;
import com.numi.modules.template.entity.TemplateItem;

import java.util.List;
import java.util.UUID;

public interface TemplateService {

    List<Template> list(UUID userId);

    Template get(UUID userId, UUID templateId);

    Template create(UUID userId, CreateTemplateRequest request);

    Template update(UUID userId, UUID templateId, CreateTemplateRequest request);

    void delete(UUID userId, UUID templateId);

    TemplateItem addItem(UUID userId, UUID templateId, TemplateItemRequest request);

    TemplateItem updateItem(UUID userId, UUID templateId, UUID itemId, TemplateItemRequest request);

    void removeItem(UUID userId, UUID templateId, UUID itemId);

    ApplyTemplateResponse apply(UUID userId, UUID templateId, ApplyTemplateRequest request);
}
