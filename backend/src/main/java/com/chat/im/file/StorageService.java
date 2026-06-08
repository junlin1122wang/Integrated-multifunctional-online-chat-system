package com.chat.im.file;

import com.chat.im.common.enums.ContentType;
import org.springframework.web.multipart.MultipartFile;

public interface StorageService {

    FileDtos.FileUploadResponse upload(MultipartFile multipartFile, ContentType contentType, Integer durationSeconds);

    FileDtos.FileUploadResponse find(Long fileId);
}
