package com.hiddengyeongbuk.backend.catalog;

import com.hiddengyeongbuk.backend.catalog.dto.MetaLanguagesResponse;
import com.hiddengyeongbuk.backend.catalog.dto.MetaOptionsResponse;
import com.hiddengyeongbuk.backend.support.LanguageRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Meta", description = "Supported languages and option labels")
@RestController
@RequestMapping("/api/meta")
public class MetaController {

    private final MetaQueryService metaQueryService;
    private final LanguageRegistry languages;

    public MetaController(MetaQueryService metaQueryService, LanguageRegistry languages) {
        this.metaQueryService = metaQueryService;
        this.languages = languages;
    }

    /** 지원 언어 목록(API 명세서 §2.4). 언어 선택기가 이걸로 채워진다. */
    @Operation(summary = "Supported languages")
    @GetMapping("/languages")
    public MetaLanguagesResponse languages() {
        return metaQueryService.languages();
    }

    @Operation(summary = "Option lists and enum labels for the UI")
    @GetMapping("/options")
    public MetaOptionsResponse options(@RequestParam(required = false) String lang) {
        return metaQueryService.options(languages.resolve(lang));
    }
}
