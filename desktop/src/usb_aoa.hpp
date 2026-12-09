#pragma once

#include <libusb.h>
#include <cstdio>
#include <algorithm>

// This file is included after the existing Pad class
// and reuses State, Pad, Clock, i16 and running.

using UsbHandle = std::unique_ptr<
    libusb_device_handle,
    decltype(&libusb_close)
>;

static bool isAccessory(
    uint16_t vendor,
    uint16_t product
) {
    return vendor == 0x18D1 &&
           (product == 0x2D00 || product == 0x2D01);
}

static void usbCheck(int result) {
    if (result < 0) {
        throw std::runtime_error(
            libusb_error_name(result)
        );
    }
}

static std::vector<uint8_t> usbPortPath(
    libusb_device* device
) {

    uint8_t ports[8]{};

    int n = libusb_get_port_numbers(
        device,
        ports,
        sizeof(ports)
    );

    usbCheck(n);

    std::vector<uint8_t> path{
        libusb_get_bus_number(device)
    };

    path.insert(path.end(), ports, ports + n);

    return path;
}

static UsbHandle findAccessory(
    libusb_context* ctx,
    const std::vector<uint8_t>& path
) {

    libusb_device** devices = nullptr;

    auto count = libusb_get_device_list(
        ctx,
        &devices
    );

    if (count < 0) {
        throw std::runtime_error(
            "Unable to enumerate USB devices"
        );
    }

    UsbHandle handle(nullptr, &libusb_close);

    try {

        for (ssize_t i = 0; i < count; ++i) {

            libusb_device_descriptor desc{};

            if (libusb_get_device_descriptor(
                    devices[i], &desc
                ) != 0) {
                continue;
            }

            if (!isAccessory(
                    desc.idVendor,
                    desc.idProduct
                )) {
                continue;
            }

            if (usbPortPath(devices[i]) != path) {
                continue;
            }

            libusb_device_handle* raw = nullptr;

            if (libusb_open(devices[i], &raw) == 0) {
                handle.reset(raw);
                break;
            }
        }

    } catch (...) {

        libusb_free_device_list(devices, 1);
        throw;
    }

    libusb_free_device_list(devices, 1);

    return handle;
}

static void enterAccessoryMode(
    libusb_device_handle* device
) {

    unsigned char version[2]{};

    // AOA request 51: Get protocol version
    int result = libusb_control_transfer(
        device,
        0xC0,
        51,
        0,
        0,
        version,
        2,
        1000
    );

    if (result != 2 ||
        (version[0] | (version[1] << 8)) < 1) {

        throw std::runtime_error(
            "Phone does not expose AOA protocol"
        );
    }

    const char* strings[] = {

        "Niv-Setu",                 // Manufacturer
        "Gamepad",                  // Model
        "Nivesh Setu Controller",   // Description
        "0.2.1",                    // Version
        "",                         // URI
        "NIV-USB-001"               // Serial
    };

    // AOA request 52: Send accessory information
    for (int i = 0; i < 6; ++i) {

        auto* data =
            reinterpret_cast<unsigned char*>(
                const_cast<char*>(strings[i])
            );

        int length = std::strlen(strings[i]) + 1;

        result = libusb_control_transfer(
            device,
            0x40,
            52,
            0,
            i,
            data,
            length,
            1000
        );

        if (result != length) {

            throw std::runtime_error(
                "Failed to send AOA identification"
            );
        }
    }

    // AOA request 53: Start accessory mode
    result = libusb_control_transfer(
        device,
        0x40,
        53,
        0,
        0,
        nullptr,
        0,
        1000
    );

    // The phone may disconnect immediately to re-enumerate.
    if (result < 0 &&
        result != LIBUSB_ERROR_NO_DEVICE) {

        usbCheck(result);
    }
}

static uint8_t findUsbInputEndpoint(
    libusb_device_handle* handle
) {

    libusb_config_descriptor* config = nullptr;

    usbCheck(
        libusb_get_active_config_descriptor(
            libusb_get_device(handle),
            &config
        )
    );

    uint8_t endpoint = 0;

    for (int i = 0; i < config->bNumInterfaces; ++i) {

        const auto& interface = config->interface[i];

        for (int j = 0; j < interface.num_altsetting; ++j) {

            const auto& alt = interface.altsetting[j];

            // AOA data interface is interface zero.
            // Do not claim the separate ADB interface.
            if (alt.bInterfaceNumber != 0 ||
                alt.bAlternateSetting != 0) {
                continue;
            }

            for (int k = 0; k < alt.bNumEndpoints; ++k) {

                const auto& ep = alt.endpoint[k];

                bool bulk =
                    (ep.bmAttributes &
                     LIBUSB_TRANSFER_TYPE_MASK)
                    == LIBUSB_TRANSFER_TYPE_BULK;

                bool input =
                    (ep.bEndpointAddress &
                     LIBUSB_ENDPOINT_DIR_MASK)
                    == LIBUSB_ENDPOINT_IN;

                if (bulk && input) {
                    endpoint = ep.bEndpointAddress;
                    break;
                }
            }
        }
    }

    libusb_free_config_descriptor(config);

    if (endpoint == 0) {

        throw std::runtime_error(
            "AOA bulk input endpoint not found"
        );
    }

    return endpoint;
}

template<class Submit,class Release,class KeepRunning>
static int runUsbSession(UsbHandle phone,Submit submit,Release release,KeepRunning keepRunning) {
    const uint8_t endpoint =
        findUsbInputEndpoint(phone.get());

    usbCheck(
        libusb_claim_interface(
            phone.get(),
            0
        )
    );

    std::cout
        << "Niv-Setu Direct USB ready\n"
        << "Select Direct USB in the Android app\n"
        << std::flush;

    constexpr size_t PACKET_SIZE = 17;

    constexpr uint8_t MAGIC[] = {
        'N', 'I', 'V', 'U'
    };

    std::array<uint8_t, 16384> data{};

    std::vector<uint8_t> buffer;
    buffer.reserve(data.size() + PACKET_SIZE);

    auto last = Clock::now();

    bool active = false;

    while (keepRunning()) {

        int received = 0;

        int result = libusb_bulk_transfer(
            phone.get(),
            endpoint,
            data.data(),
            static_cast<int>(data.size()),
            &received,
            50
        );

        if (result == LIBUSB_ERROR_NO_DEVICE) {

            std::cout << "USB cable disconnected\n";

            break;
        }

        if (result != 0 &&
            result != LIBUSB_ERROR_TIMEOUT &&
            result != LIBUSB_ERROR_INTERRUPTED) {

            usbCheck(result);
        }

        if (received > 0) {

            buffer.insert(
                buffer.end(),
                data.begin(),
                data.begin() + received
            );
        }

        size_t offset = 0;

        while (buffer.size() - offset >= PACKET_SIZE) {

            const uint8_t* frame =
                buffer.data() + offset;

            if (std::memcmp(frame, MAGIC, 4) != 0) {
                ++offset;
                continue;
            }

            const uint8_t* p = frame + 4;

            State state {

                int(p[0]) | (int(p[1]) << 8),

                p[2],

                i16(p + 3),
                i16(p + 5),

                i16(p + 7),
                i16(p + 9),

                p[11],
                p[12]
            };

            offset += PACKET_SIZE;

            if (state.hat > 8 ||
                (state.buttons & ~0x1FFF) != 0 ||
                state.lx == -32768 ||
                state.ly == -32768 ||
                state.rx == -32768 ||
                state.ry == -32768) {

                continue;
            }

            if (!submit(state)) continue;

            last = Clock::now();

            if (!active) {

                active = true;

                std::cout
                    << "USB controller connected\n"
                    << std::flush;
            }
        }

        if (offset > 0) {

            buffer.erase(
                buffer.begin(),
                buffer.begin() + offset
            );
        }

        // Safety watchdog - release all buttons
        // if the Android application stops responding.
        if (active &&
            Clock::now() - last >
                std::chrono::milliseconds(250)) {

            release();

            active = false;

            std::cout
                << "USB timeout: controller neutralized\n"
                << std::flush;
        }
    }

    release();

    libusb_release_interface(phone.get(), 0);

    return 0;
}

static int runUsb(const std::string& deviceId) {

    unsigned int vendor = 0;
    unsigned int product = 0;

    char extra;

    if (std::sscanf(
            deviceId.c_str(),
            "%x:%x%c",
            &vendor,
            &product,
            &extra
        ) != 2 ||
        vendor > 0xFFFF ||
        product > 0xFFFF) {

        throw std::runtime_error(
            "Expected USB ID in VID:PID format"
        );
    }

    libusb_context* rawContext = nullptr;

    usbCheck(libusb_init(&rawContext));

    std::unique_ptr<
        libusb_context,
        decltype(&libusb_exit)
    > context(rawContext, &libusb_exit);

    UsbHandle phone(
        libusb_open_device_with_vid_pid(
            context.get(),
            vendor,
            product
        ),
        &libusb_close
    );

    if (!phone) {

        throw std::runtime_error(
            "Phone not found or USB permission denied"
        );
    }

    const auto path = usbPortPath(
        libusb_get_device(phone.get())
    );

    if (!isAccessory(vendor, product)) {

        std::cout
            << "Switching phone into AOA mode...\n";

        enterAccessoryMode(phone.get());

        phone.reset();

        // Wait for the phone to re-enumerate.
        for (int i = 0; i < 60 && running; ++i) {

            usleep(100000);

            phone = findAccessory(
                context.get(),
                path
            );

            if (phone) break;
        }
    }

    if (!running) return 0;

    if (!phone) {

        throw std::runtime_error(
            "Accessory not detected after mode switch"
        );
    }

    Pad pad;
    pad.apply(State{});
    return runUsbSession(std::move(phone),[&](const State& s){pad.apply(s);return true;},[&](){pad.apply(State{});},[](){return running!=0;});
}
