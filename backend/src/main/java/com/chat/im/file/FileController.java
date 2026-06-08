package com.chat.im.file;

import com.chat.im.common.api.ApiResponse;
import com.chat.im.common.enums.ContentType;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final StorageService storageService;

    @PostMapping("/upload")
    public ApiResponse<FileDtos.FileUploadResponse> upload(
        @RequestParam("file") MultipartFile file,
        @RequestParam("contentType") ContentType contentType,
        @RequestParam(value = "durationSeconds", required = false) Integer durationSeconds
    ) {
        return ApiResponse.ok("File uploaded", storageService.upload(file, contentType, durationSeconds));
    }

    @GetMapping("/{fileId}")
    public ApiResponse<FileDtos.FileUploadResponse> detail(@PathVariable Long fileId) {
        return ApiResponse.ok(storageService.find(fileId));
    }
}
