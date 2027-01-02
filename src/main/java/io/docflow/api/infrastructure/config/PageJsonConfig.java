package io.docflow.api.infrastructure.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.EnableSpringDataWebSupport;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

/**
 * A Page returned by a controller is written as {"content": [...], "page": {size, number,
 * totalElements, totalPages}}, the shape Spring Data keeps stable between versions. Without
 * this, Spring writes its internal PageImpl fields, which it does not promise to keep.
 */
@Configuration
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
public class PageJsonConfig {
}
