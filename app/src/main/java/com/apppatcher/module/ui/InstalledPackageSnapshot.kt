package com.apppatcher.module.ui

/**
 * Tạo snapshot package đã cài, loại bỏ package trùng và tên rỗng.
 * Hàm thuần để có thể kiểm thử JVM, không phụ thuộc Android PackageManager.
 */
internal fun installedPackageSnapshot(
    packages: Iterable<String>,
    isInstalled: (String) -> Boolean,
): Set<String> {
    val result = LinkedHashSet<String>()
    for (packageName in packages) {
        if (packageName.isNotBlank() && packageName !in result && isInstalled(packageName)) {
            result.add(packageName)
        }
    }
    return result
}
