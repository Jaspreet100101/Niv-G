#pragma once
#include <mutex>
#include <chrono>

// A single virtual pad; the first transport sending valid input owns it until
// disconnect or the existing 250 ms idle timeout. No duplicate gamepads.
template<class PadT>
class InputMuxT {
    PadT& pad;
    std::mutex mutex;
    enum class Owner { None, Udp, Usb } owner=Owner::None;
    Clock::time_point last=Clock::now();
    void expire() {
        if(owner!=Owner::None && Clock::now()-last>std::chrono::milliseconds(250)) {
            pad.apply(State{}); owner=Owner::None;
        }
    }
public:
    explicit InputMuxT(PadT& p):pad(p) { pad.apply(State{}); }
    bool submit(bool usb,const State& s) {
        std::lock_guard<std::mutex> lock(mutex);expire();
        const auto next=usb?Owner::Usb:Owner::Udp;
        if(owner!=Owner::None && owner!=next)return false;
        pad.apply(s);owner=next;last=Clock::now();return true;
    }
    void release(bool usb) {
        std::lock_guard<std::mutex> lock(mutex);
        if(owner==(usb?Owner::Usb:Owner::Udp)){pad.apply(State{});owner=Owner::None;}
    }
    bool udpActive(){std::lock_guard<std::mutex> lock(mutex);expire();return owner==Owner::Udp;}
};
