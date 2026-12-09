#pragma once
#include <filesystem>
#include <thread>
#include <mutex>
#include <set>
#include <sstream>
#include <iomanip>

#include "input_mux.hpp"
using InputMux=InputMuxT<Pad>;
using UsbIds=std::set<std::pair<unsigned,unsigned>>;
static UsbIds parseUsbIds(const std::string& text){
    UsbIds ids;std::istringstream in(text);std::string id;
    while(std::getline(in,id,',')){
        unsigned v=0,p=0;char extra;
        if(id.size()!=9||id[4]!=':'||id.find_first_not_of("0123456789abcdefABCDEF:")!=std::string::npos||std::sscanf(id.c_str(),"%x:%x%c",&v,&p,&extra)!=2||v>65535||p>65535)
            throw std::runtime_error("NIV_USB_IDS must contain comma-separated VID:PID values");
        ids.emplace(v,p);
    }
    if(ids.empty())throw std::runtime_error("NIV_USB_IDS cannot be empty");
    return ids;
}
// Protect an already active tethering interface from AOA mode switching.
static bool hasUsbNetwork(const std::vector<uint8_t>& path){
    if(path.size()<2)return false;
    std::string name=std::to_string(path[0])+"-"+std::to_string(path[1]);
    for(size_t i=2;i<path.size();++i)name+="."+std::to_string(path[i]);
    std::error_code ec;
    for(std::filesystem::directory_iterator it("/sys/bus/usb/devices",ec),end;!ec&&it!=end;it.increment(ec)){
        const auto n=it->path().filename().string();
        if(n.rfind(name+":",0)==0){
            std::error_code e;
            if(std::filesystem::is_directory(it->path()/"net",e)){
                std::filesystem::directory_iterator net(it->path()/"net",e),empty;
                if(!e&&net!=empty)return true;
            }
        }
    }
    return false;
}
static void usbAutoLoop(InputMux& mux,const UsbIds& ids,const std::atomic<bool>& quit){
    std::string previousError;
    auto pause=[&](int ms){for(int i=0;i<ms/50&&!quit.load();++i)std::this_thread::sleep_for(std::chrono::milliseconds(50));};
    while(!quit.load()){
        try{
            libusb_context* raw=nullptr;usbCheck(libusb_init(&raw));
            std::unique_ptr<libusb_context,decltype(&libusb_exit)> context(raw,&libusb_exit);
            libusb_device** devices=nullptr;auto count=libusb_get_device_list(raw,&devices);usbCheck(static_cast<int>(count));
            auto freeList=[](libusb_device** p){libusb_free_device_list(p,1);};
            std::unique_ptr<libusb_device*,decltype(freeList)> list(devices,freeList);
            // Do not probe arbitrary USB devices. Only the configured phone IDs
            // and already-enumerated AOA data devices are considered.
            struct Candidate { libusb_device* dev; bool accessory; std::vector<uint8_t> path; };
            std::vector<Candidate> candidates;
            for(ssize_t i=0;i<count;++i){
                libusb_device_descriptor d{};if(libusb_get_device_descriptor(devices[i],&d)!=0)continue;
                const bool aoa=isAccessory(d.idVendor,d.idProduct);
                if(!aoa&&!ids.count({d.idVendor,d.idProduct}))continue;
                auto path=usbPortPath(devices[i]);if(!aoa&&hasUsbNetwork(path))continue;
                candidates.push_back({devices[i],aoa,std::move(path)});
            }
            if(candidates.empty()||mux.udpActive()){pause(500);continue;}
            if(candidates.size()!=1){if(previousError!="multiple"){std::cerr<<"USB auto: multiple candidate phones; disconnect extras or narrow NIV_USB_IDS\n";previousError="multiple";}pause(1000);continue;}
            auto c=candidates.front();libusb_device_handle* h=nullptr;usbCheck(libusb_open(c.dev,&h));
            UsbHandle phone(h,&libusb_close);
            if(!c.accessory){
                if(mux.udpActive()||hasUsbNetwork(c.path)){pause(500);continue;}
                std::cout<<"USB auto: switching configured phone to AOA\n"<<std::flush;
                enterAccessoryMode(phone.get());phone.reset();
                for(int i=0;i<60&&!quit.load();++i){pause(100);if(quit.load())break;phone=findAccessory(raw,c.path);if(phone)break;}
            }
            if(quit.load())break;
            if(!phone)throw std::runtime_error("Accessory not detected after mode switch");
            previousError.clear();
            // Keep the original USB framing and validation. Only route the
            // decoded state to the shared virtual controller.
            runUsbSession(std::move(phone),[&](const State& s){return mux.submit(true,s);},[&](){mux.release(true);},[&](){return !quit.load();});
            mux.release(true);pause(500);
        }catch(const std::exception& e){
            try{mux.release(true);}catch(...){}
            if(previousError!=e.what()){std::cerr<<"USB auto: "<<e.what()<<" (retrying)\n";previousError=e.what();}
            pause(2000);
        }
    }
}
