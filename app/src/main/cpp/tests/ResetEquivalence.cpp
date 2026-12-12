// Standalone experiment; not linked into the app. No microphone, network or speech files.
#include "MicroWakeWordEngine.h"
#include <algorithm>
#include <array>
#include <chrono>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <iterator>
#include <memory>
#include <set>
#include <stdexcept>
#include <string>
#include <vector>

struct ResetLabAccess {
    static bool reset(MicroWakeWordEngine& e) {
        if (!e.isInitialized() || e.interpreter_->Reset() != kTfLiteOk) return false;
        e.reset();
        e.lastWindowMean_ = -1.f;
        e.lastIgnoreWindows_ = -100;
        return true;
    }
    static int stride(const MicroWakeWordEngine& e) { return e.stride_; }
    static int phase(const MicroWakeWordEngine& e) { return e.currentStrideStep_; }
    static int raw(MicroWakeWordEngine& e) {
        return e.lastWindowMean_ < 0.f ? -1 : e.interpreter_->output(0)->data.uint8[0];
    }
    static size_t used(MicroWakeWordEngine& e) { return e.interpreter_->arena_used_bytes(); }
    static void frontendOnly(MicroWakeWordEngine& e) {
        e.reset(); e.lastWindowMean_ = -1.f; e.lastIgnoreWindows_ = -100;
    }
    static void simulatePostHit(MicroWakeWordEngine& e) { e.resetDetectionState(); }
};

using Clock=std::chrono::steady_clock;
using Engine=MicroWakeWordEngine;
using PCM=std::array<int16_t,160>;
static void require(bool ok,const std::string& msg) {
    if(!ok) throw std::runtime_error(msg);
}
static uint32_t next(uint32_t& s) { s=s*1664525u+1013904223u; return s; }
static PCM block(int index,uint32_t& seed,int pattern) {
    PCM p{};
    for(int k=0;k<160;++k) {
        const int n=index*160+k;
        const int noise=int(next(seed)>>16)-32768;
        int x=0;
        switch(pattern%4) {
        case 0: x=(index%90<20)?0:noise/8;break;
        case 1: x=((n%53)*2-52)*95+noise/32;break;
        case 2: x=(index%37<18)?noise/2:0;break;
        case 3: x=((n%127)*2-126)*43+((n%31)*2-30)*50+noise/16;break;
        }
        p[k]=static_cast<int16_t>(x);
    }
    return p;
}
static std::vector<uint8_t> readModel(const char* path) {
    std::ifstream in(path,std::ios::binary);
    require(bool(in),std::string("cannot read ")+path);
    std::vector<uint8_t> bytes((std::istreambuf_iterator<char>(in)),{});
    require(bytes.size()>8 && bytes[4]=='T' && bytes[5]=='F' && bytes[6]=='L' && bytes[7]=='3',"invalid model");
    return bytes;
}
static std::unique_ptr<Engine> create(const std::vector<uint8_t>& b,float threshold,int window) {
    auto e=std::make_unique<Engine>(b.data(),b.size(),16000,10,threshold,window);
    require(e->isInitialized(),"engine initialization failed");
    return e;
}
static void prime(Engine& e,int count,int pattern,uint32_t seed) {
    for(int j=0;j<count;++j) {
        auto p=block(j,seed,pattern);
        (void)e.processAudio(p.data(),p.size());
    }
}
static void run(const char* model,const char* path,float threshold,int window) {
    const auto bytes=readModel(path);
    auto candidate=create(bytes,threshold,window);
    const auto arena=ResetLabAccess::used(*candidate);
    const int stride=ResetLabAccess::stride(*candidate);
    require(stride>0,"invalid stride");
    const std::array<int,14> primes={0,3,4,5,101,303,602,1,2,37,407,507,900,23};
    size_t comparisons=0,hits=0,negativeDifferences=0;
    int64_t resetUs=0,createUs=0;
    std::set<int> outputs;
    for(size_t cycle=0;cycle<primes.size();++cycle) {
        // cycle 0 resets before first Invoke; later cycles reuse the same instance.
        prime(*candidate,primes[cycle],int(cycle%4),0x51af1234u+uint32_t(cycle));
        if(cycle==7) ResetLabAccess::simulatePostHit(*candidate);
        auto start=Clock::now();
        require(ResetLabAccess::reset(*candidate),"interpreter reset failed");
        resetUs+=std::chrono::duration_cast<std::chrono::microseconds>(Clock::now()-start).count();
        require(ResetLabAccess::used(*candidate)==arena,"persistent arena usage changed");
        start=Clock::now();
        auto fresh=create(bytes,threshold,window);
        createUs+=std::chrono::duration_cast<std::chrono::microseconds>(Clock::now()-start).count();
        uint32_t seed=0x9c014125u+uint32_t(cycle);
        size_t count=0;
        for(int j=0;j<600;++j) {
            PCM p=j<100?PCM{}:block(j,seed,int(cycle%4));
            const bool a=fresh->processAudio(p.data(),p.size());
            const bool b=candidate->processAudio(p.data(),p.size());
            const int ar=ResetLabAccess::raw(*fresh),br=ResetLabAccess::raw(*candidate);
            if(a!=b || ar!=br || fresh->lastWindowMean()!=candidate->lastWindowMean()
                || fresh->lastIgnoreWindows()!=candidate->lastIgnoreWindows()
                || ResetLabAccess::phase(*fresh)!=ResetLabAccess::phase(*candidate)) {
                throw std::runtime_error(std::string(model)+" divergence cycle="+std::to_string(cycle)
                    +" block="+std::to_string(j)+" fresh_raw="+std::to_string(ar)+" reset_raw="+std::to_string(br));
            }
            if(ar>=0) {++count; outputs.insert(ar);}
            if(a)++hits;
        }
        require(count==size_t((600-2)/stride),"unexpected number of inferences");
        comparisons+=count;
        std::cout<<model<<" cycle="<<cycle<<" prime_blocks="<<primes[cycle]<<" equal_inferences="<<count<<"\n";
    }
    // Negative control: reset only the frontend/decision state, leaving resources dirty.
    // Feed the same nonzero PCM immediately, not 1s of silence that could hide the effect.
    for(int trial=0;trial<4;++trial) {
        auto dirty=create(bytes,threshold,window);
        auto fresh=create(bytes,threshold,window);
        prime(*dirty,301+trial,trial,0x76543210u+uint32_t(trial));
        ResetLabAccess::frontendOnly(*dirty);
        uint32_t seed=0x55667700u+uint32_t(trial);
        for(int j=0;j<300;++j) {
            auto p=block(j,seed,(trial+1)%4);
            (void)dirty->processAudio(p.data(),p.size());
            (void)fresh->processAudio(p.data(),p.size());
            if(ResetLabAccess::raw(*dirty)!=ResetLabAccess::raw(*fresh))++negativeDifferences;
        }
    }
    require(outputs.size()>1,"non-vacuity: raw probability never changed");
    require(negativeDifferences>0,"negative control inconclusive: no dirty-state effect observed");
    std::cout<<"PASS "<<model<<" stride="<<stride<<" cycles="<<primes.size()<<" equal_inferences="<<comparisons
             <<" distinct_outputs="<<outputs.size()<<" negative_control_differences="<<negativeDifferences
             <<" synthetic_hits="<<hits<<" arena_bytes="<<arena
             <<" mean_reset_us="<<resetUs/int64_t(primes.size())
             <<" mean_create_us="<<createUs/int64_t(primes.size())<<"\n";
}
int main(int argc,char** argv) {
    try {
        require(argc==3,"usage: friday_reset_lab hey_friday.tflite okay_nabu.tflite");
        std::cout<<"pointer_bits="<<sizeof(void*)*8<<"\n";
        run("friday",argv[1],0.66f,10);
        run("nabu",argv[2],0.85f,5);
        std::cout<<"PASS reset equivalence; synthetic PCM only\n";
        return 0;
    } catch(const std::exception& ex) {
        std::cerr<<"FAIL "<<ex.what()<<"\n";
        return 1;
    }
}
