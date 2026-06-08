package com.chat.im.file;

import com.chat.im.common.config.AppProperties;
import com.chat.im.common.enums.ContentType;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class FileStorageService implements StorageService {

    private static final long MAX_BYTES = 10L * 1024 * 1024;

    private final AppProperties appProperties;
    private final FileAssetRepository fileAssetRepository;
    private final UserService userService;

    @Override
    @Transactional
    public FileDtos.FileUploadResponse upload(MultipartFile multipartFile, ContentType contentType, Integer durationSeconds) {
        if (multipartFile == null || multipartFile.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "File is required");
        }
        if (multipartFile.getSize() > MAX_BYTES) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "File exceeds 10MB limit");
        }
        if (contentType == ContentType.IMAGE
            && multipartFile.getContentType() != null
            && !multipartFile.getContentType().startsWith("image/")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Image upload requires image content type");
        }
        if (contentType == ContentType.AUDIO && durationSeconds != null && durationSeconds > 60) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Audio exceeds 60 seconds");
        }
        User owner = userService.requireUser(SecurityUtils.currentUser().getId());
        String extension = extensionOf(multipartFile.getOriginalFilename());
        String storageKey = UUID.randomUUID() + extension;
        Path root = Paths.get(appProperties.storage().root()).toAbsolutePath();
        Path destination = root.resolve(storageKey);
        try {
            Files.createDirectories(root);
            Files.copy(multipartFile.getInputStream(), destination, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to store file");
        }

        FileAsset asset = new FileAsset();
        asset.setOwner(owner);
        asset.setOriginalName(multipartFile.getOriginalFilename());
        asset.setStorageKey(storageKey);
        asset.setAccessUrl("/uploads/" + storageKey);
        asset.setMimeType(multipartFile.getContentType());
        asset.setContentType(contentType);
        asset.setSize(multipartFile.getSize());
        asset.setDurationSeconds(durationSeconds);
        FileAsset saved = fileAssetRepository.save(asset);

        return new FileDtos.FileUploadResponse(
            saved.getId(),
            saved.getOriginalName(),
            saved.getAccessUrl(),
            saved.getMimeType(),
            saved.getContentType(),
            saved.getSize(),
            saved.getDurationSeconds());
    }

    @Override
    public FileDtos.FileUploadResponse find(Long fileId) {
        FileAsset file = fileAssetRepository.findById(fileId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "File not found"));
        return new FileDtos.FileUploadResponse(
            file.getId(),
            file.getOriginalName(),
            file.getAccessUrl(),
            file.getMimeType(),
            file.getContentType(),
            file.getSize(),
            file.getDurationSeconds());
    }

    private String extensionOf(String filename) {
        if (filename == null || !filename.contains(".")) {
            return "";
        }
        return filename.substring(filename.lastIndexOf('.'));
    }
}
