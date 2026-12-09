cmake_minimum_required(VERSION 3.16)

project(niv_setu LANGUAGES CXX)

find_package(OpenSSL REQUIRED)
find_package(Threads REQUIRED)

find_package(PkgConfig REQUIRED)

pkg_check_modules(
    LIBUSB
    REQUIRED
    IMPORTED_TARGET
    libusb-1.0
)

add_executable(
    niv-setu
    src/main.cpp
)

target_compile_features(
    niv-setu
    PRIVATE
    cxx_std_17
)

target_compile_options(
    niv-setu
    PRIVATE
    -Wall
    -Wextra
    -Wpedantic
)

target_link_libraries(
    niv-setu
    PRIVATE
    Threads::Threads
    OpenSSL::Crypto
    PkgConfig::LIBUSB
)

install(
    TARGETS niv-setu
    RUNTIME DESTINATION bin
)