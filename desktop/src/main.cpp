#include <linux/uinput.h>
#include <linux/input.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <arpa/inet.h>
#include <poll.h>
#include <fcntl.h>
#include <unistd.h>
#include <openssl/hmac.h>
#include <openssl/crypto.h>
#include <array>
#include <chrono>
#include <csignal>
#include <cstdint>
#include <cstring>
#include <cerrno>
#include <cstdlib>
#include <iostream>
#include <memory>
#include <stdexcept>
#include <string>
#include <unordered_set>
#include <vector>
#include <atomic>
#include <thread>
#include <mutex>
// #include "usb_aoa.hpp"




using Clock=std::chrono::steady_clock;
static volatile std::sig_atomic_t running=1;
static void stop(int){running=0;}
static void check(bool ok,const char* msg){if(!ok)throw std::runtime_error(std::string(msg)+": "+std::strerror(errno));}
static uint32_t u32(const uint8_t* p){return uint32_t(p[0])|(uint32_t(p[1])<<8)|(uint32_t(p[2])<<16)|(uint32_t(p[3])<<24);}
static uint64_t u64(const uint8_t* p){return uint64_t(u32(p))|(uint64_t(u32(p+4))<<32);}
static int i16(const uint8_t* p){int x=int(p[0])|(int(p[1])<<8);return x>=32768?x-65536:x;}
struct State{int buttons=0,hat=8,lx=0,ly=0,rx=0,ry=0,lt=0,rt=0;};
static constexpr std::array<int,13> keys={BTN_SOUTH,BTN_EAST,BTN_WEST,BTN_NORTH,BTN_TL,BTN_TR,BTN_SELECT,BTN_START,BTN_THUMBL,BTN_THUMBR,BTN_MODE,BTN_TL2,BTN_TR2};
static constexpr std::array<int,8> axes={ABS_X,ABS_Y,ABS_RX,ABS_RY,ABS_Z,ABS_RZ,ABS_HAT0X,ABS_HAT0Y};


class Pad{
 int fd=-1; State last{}; bool first=true;
 static std::array<int,8> values(const State&s){static constexpr int hx[]={0,1,1,1,0,-1,-1,-1,0},hy[]={-1,-1,0,1,1,1,0,-1,0};return {s.lx,s.ly,s.rx,s.ry,s.lt,s.rt,hx[s.hat],hy[s.hat]};}
 public:
 Pad(){fd=open("/dev/uinput",O_WRONLY|O_CLOEXEC);check(fd>=0,"open /dev/uinput (see README)");try{
  check(ioctl(fd,UI_SET_EVBIT,EV_KEY)>=0,"EV_KEY");check(ioctl(fd,UI_SET_EVBIT,EV_ABS)>=0,"EV_ABS");
  for(int k:keys)check(ioctl(fd,UI_SET_KEYBIT,k)>=0,"key bit");
  for(size_t i=0;i<axes.size();++i){int a=axes[i];check(ioctl(fd,UI_SET_ABSBIT,a)>=0,"axis bit");uinput_abs_setup s{};s.code=a;s.absinfo.minimum=i<4?-32767:i<6?0:-1;s.absinfo.maximum=i<4?32767:i<6?255:1;check(ioctl(fd,UI_ABS_SETUP,&s)>=0,"axis setup");}
  uinput_setup setup{};std::strncpy(setup.name,"Niv-Setu Gamepad",UINPUT_MAX_NAME_SIZE-1);setup.id.bustype=BUS_VIRTUAL;setup.id.vendor=0x1209;setup.id.product=0x4e49;setup.id.version=1;
  check(ioctl(fd,UI_DEV_SETUP,&setup)>=0,"device setup");check(ioctl(fd,UI_DEV_CREATE)>=0,"device create");
 }catch(...){close(fd);throw;}}

    ~Pad() {
        if (fd >= 0) {
            try {
                apply(State{});
            } catch (...) {}

            ioctl(fd, UI_DEV_DESTROY);
            close(fd);
        }
    }

    void apply(const State& s) {

        std::array<input_event, 24> ev{};
        size_t n = 0;

        auto add = [&](int t, int c, int v) {
            ev[n].type = t;
            ev[n].code = c;
            ev[n++].value = v;
        };

        for (size_t i = 0; i < keys.size(); ++i) {
            if (first || ((s.buttons ^ last.buttons) & (1 << i))) {
                add(EV_KEY, keys[i], (s.buttons >> i) & 1);
            }
        }

        auto a = values(s);
        auto b = values(last);

        for (size_t i = 0; i < a.size(); ++i) {
            if (first || a[i] != b[i]) {
                add(EV_ABS, axes[i], a[i]);
            }
        }

        if (n) {

            add(EV_SYN, SYN_REPORT, 0);

            auto bytes = n * sizeof(input_event);

            ssize_t w;

            do {
                w = write(fd, ev.data(), bytes);
            } while (w < 0 && errno == EINTR);

            check(
                w == static_cast<ssize_t>(bytes),
                "write uinput"
            );
        }

        last = s;
        first = false;
    }

}; // END OF CLASS PAD


// USB implementation must be included HERE
#include "usb_aoa.hpp"
#include "auto_usb.hpp"


static std::array<uint8_t, 32> keyFrom(const std::string& s) {

    if (
        s.size() != 64 ||
        s.find_first_not_of("0123456789abcdefABCDEF")
            != std::string::npos
    ) {
        throw std::runtime_error(
            "NIV_KEY must be 64 hex characters"
        );
    }

    std::array<uint8_t, 32> k{};

    for (size_t i = 0; i < k.size(); i++) {
        k[i] = std::stoi(
            s.substr(i * 2, 2),
            nullptr,
            16
        );
    }

    return k;
}


int main(int argc,char**argv){try{

            // Direct USB mode
        if (argc >= 2 &&
            std::string(argv[1]) == "--usb") {

            if (argc != 3) {

                std::cerr
                    << "Usage: niv-setu --usb VID:PID\n";

                return 1;
            }

            std::signal(SIGINT, stop);
            std::signal(SIGTERM, stop);

            return runUsb(argv[2]);
        }

        // Existing UDP mode continues below.
 bool dry=false,automatic=false;std::string bindIp="0.0.0.0";for(int i=1;i<argc;++i){std::string a=argv[i];if(a=="--dry-run")dry=true;else if(a=="--auto")automatic=true;else if(a=="--bind"&&i+1<argc)bindIp=argv[++i];else if(a=="--help"){std::cout<<"NIV_KEY=<64 hex> niv-setu [--auto] [--dry-run] [--bind IPv4]\nOr niv-setu --usb VID:PID\n";return 0;}else throw std::runtime_error("Unknown option: "+a);}
 if(automatic&&dry)throw std::runtime_error("--auto cannot be combined with --dry-run");
 const char* env=std::getenv("NIV_KEY");auto key=keyFrom(env?env:"");
 std::signal(SIGINT,stop);std::signal(SIGTERM,stop);
 int fd=socket(AF_INET,SOCK_DGRAM|SOCK_CLOEXEC,0);check(fd>=0,"socket");sockaddr_in addr{};addr.sin_family=AF_INET;addr.sin_port=htons(42820);if(inet_pton(AF_INET,bindIp.c_str(),&addr.sin_addr)!=1)throw std::runtime_error("Invalid bind IPv4");check(bind(fd,reinterpret_cast<sockaddr*>(&addr),sizeof(addr))==0,"bind UDP 42820");
 std::unique_ptr<Pad> pad;if(!dry)pad=std::make_unique<Pad>();
 std::unique_ptr<InputMux> mux;
 std::atomic<bool> quit{false};
 struct WorkerGuard { std::atomic<bool>& quit; std::thread worker; ~WorkerGuard(){quit.store(true);if(worker.joinable())worker.join();} } guard{quit,{}};
 if(automatic){
    mux=std::make_unique<InputMux>(*pad);
    const char* ids=std::getenv("NIV_USB_IDS");auto allowed=parseUsbIds(ids?ids:"18d1:4ee7,2717:ff48");
    guard.worker=std::thread([&,allowed](){usbAutoLoop(*mux,allowed,quit);});
    std::cout<<"USB auto detection enabled; UDP remains listening\n"<<std::flush;
 }
 std::cout<<"Niv-Setu listening on "<<bindIp<<":42820"<<(dry?" (dry run)":" (virtual gamepad ready)")<<std::endl;
 bool active=false,seen=false;uint64_t session=0;uint32_t seq=0;auto last=Clock::now();sockaddr_in peer{};std::unordered_set<uint64_t> retired;
 auto neutral=[&](){if(mux)mux->release(false);else if(pad)pad->apply(State{});};
 while(running){pollfd p{fd,POLLIN,0};int r=poll(&p,1,20);if(r<0){if(errno==EINTR)continue;check(false,"poll");}auto now=Clock::now();if(active&&now-last>std::chrono::milliseconds(250)){neutral();active=false;std::cout<<"Timeout: neutralized\n"<<std::flush;}
  if(r<=0||!(p.revents&POLLIN))continue;
  std::array<uint8_t,49>b{};sockaddr_in src{};socklen_t len=sizeof(src);auto n=recvfrom(fd,b.data(),b.size(),0,reinterpret_cast<sockaddr*>(&src),&len);if(n!=48||std::memcmp(b.data(),"NIV1",4)!=0)continue;
  unsigned int hlen=0;unsigned char hash[EVP_MAX_MD_SIZE];if(!HMAC(EVP_sha256(),key.data(),key.size(),b.data(),32,hash,&hlen)||hlen<16||CRYPTO_memcmp(hash,b.data()+32,16)!=0)continue;
  if(b[18]>8||b[29]||b[30]||b[31])continue;
  auto sid=u64(b.data()+4);auto sn=u32(b.data()+12);if(active&&(sid!=session||src.sin_addr.s_addr!=peer.sin_addr.s_addr||src.sin_port!=peer.sin_port))continue;
  if(seen&&sid==session){uint32_t delta=sn-seq;if(delta==0||delta>=0x80000000u)continue;}
  else if(retired.count(sid))continue;
  State s{int(b[16])|(int(b[17])<<8),b[18],i16(b.data()+19),i16(b.data()+21),i16(b.data()+23),i16(b.data()+25),b[27],b[28]};
  if(s.lx==-32768||s.ly==-32768||s.rx==-32768||s.ry==-32768)continue;
  if(mux&&!mux->submit(false,s))continue;
  if(!active){if(seen&&session!=sid){if(retired.size()>=4096)throw std::runtime_error("Session limit: restart receiver");retired.insert(session);}std::cout<<"Controller connected\n"<<std::flush;}
  active=seen=true;session=sid;seq=sn;peer=src;last=now;
  if(pad){if(!mux)pad->apply(s);}else std::cout<<"seq="<<sn<<" buttons="<<s.buttons<<" hat="<<s.hat<<" L="<<s.lx<<","<<s.ly<<" R="<<s.rx<<","<<s.ry<<" triggers="<<s.lt<<","<<s.rt<<std::endl;
  sendto(fd,b.data(),48,0,reinterpret_cast<sockaddr*>(&src),len);
 }
 neutral();close(fd);return 0;
 }catch(const std::exception&e){std::cerr<<"Niv-Setu: "<<e.what()<<'\n';return 1;}}
