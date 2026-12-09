#include <chrono>
#include <thread>
#include <cassert>
#include <iostream>
using Clock=std::chrono::steady_clock;
struct State{ int buttons=0; };
struct FakePad{ State current; void apply(const State& s){ current=s; } };
#include "../desktop/src/input_mux.hpp"
int main(){FakePad pad;InputMuxT<FakePad> mux(pad);assert(mux.submit(false,{1}));assert(pad.current.buttons==1);assert(mux.udpActive());assert(!mux.submit(true,{2}));assert(pad.current.buttons==1);mux.release(true);assert(pad.current.buttons==1);mux.release(false);assert(pad.current.buttons==0);assert(mux.submit(true,{2}));assert(!mux.submit(false,{3}));std::this_thread::sleep_for(std::chrono::milliseconds(280));assert(mux.submit(false,{3}));assert(pad.current.buttons==3);mux.release(false);assert(pad.current.buttons==0);std::cout<<"PASS shared controller ownership, release and timeout handover\n";}
