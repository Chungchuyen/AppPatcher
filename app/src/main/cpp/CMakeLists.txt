cmake_minimum_required(VERSION 3.22.1)
project(apppatcher_native LANGUAGES CXX)
add_library(zalo_recorder_guard SHARED recorder_guard.cpp)
target_compile_features(zalo_recorder_guard PRIVATE cxx_std_20)
target_compile_options(zalo_recorder_guard PRIVATE -Wall -Wextra -Werror -fvisibility=hidden)
target_link_options(zalo_recorder_guard PRIVATE -Wl,--exclude-libs,ALL)
target_link_libraries(zalo_recorder_guard PRIVATE dl)

# Thư viện JNI riêng cho module Google Photos (ghi Build.* trên Android 17),
# chỉ nạp trong tiến trình Photos qua ModuleNativeLoader.
add_library(photos_build SHARED photos_build.cpp)
target_compile_features(photos_build PRIVATE cxx_std_20)
target_compile_options(photos_build PRIVATE -Wall -Wextra -Werror -fvisibility=hidden)
target_link_options(photos_build PRIVATE -Wl,--exclude-libs,ALL)
