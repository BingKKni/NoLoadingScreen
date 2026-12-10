#include <jni.h>
#include <jvmti.h>
#include <windows.h>
#include <bcrypt.h>
#include <array>
#include <fstream>
#include <iomanip>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>
#pragma comment(lib, "bcrypt.lib")

// Test-only debugger observer. No class transformation or renderer JNI calls.
static jvmtiEnv* ti;
static std::mutex lock;
static std::ofstream logFile;
static std::array<long long, 5> counts{};
static bool valid = true;
struct Site { jlocation bci; int counter; };
struct Target {
    std::string owner, name, descriptor, hash;
    std::vector<Site> sites;
    jmethodID method = nullptr;
};
static std::vector<Target> targets;
static thread_local int compiling = 0;

static std::string sha256(const unsigned char* data, int size) {
    unsigned char digest[32];
    if (BCryptHash(BCRYPT_SHA256_ALG_HANDLE, nullptr, 0,
            const_cast<PUCHAR>(data), size, digest, 32) != 0) return "hash-error";
    std::ostringstream out;
    for (auto c : digest) out << std::hex << std::setw(2) << std::setfill('0') << int(c);
    return out.str();
}
static void check(jvmtiError error, const char* operation) {
    if (error != JVMTI_ERROR_NONE) {
        valid = false;
        logFile << "ERROR " << operation << " " << error << std::endl;
    }
}
static void snapshot(const char* phase) {
    logFile << "SNAPSHOT " << phase << " " << GetTickCount64() << " " << valid;
    int resolved = 0;
    for (auto& target : targets) resolved += target.method != nullptr;
    logFile << " " << resolved << "/" << targets.size();
    for (auto count : counts) logFile << " " << count;
    logFile << std::endl;
}
static jlongArray JNICALL mark(JNIEnv* env, jclass, jstring phase) {
    const char* text = env->GetStringUTFChars(phase, nullptr);
    std::lock_guard<std::mutex> guard(lock);
    snapshot(text);
    env->ReleaseStringUTFChars(phase, text);
    jlong values[7];
    for (int i = 0; i < 5; ++i) values[i] = counts[i];
    values[5] = valid;
    values[6] = 0;
    for (auto& target : targets) values[6] += target.method != nullptr;
    auto result = env->NewLongArray(7);
    env->SetLongArrayRegion(result, 0, 7, values);
    return result;
}
static void JNICALL breakpoint(jvmtiEnv*, JNIEnv*, jthread thread, jmethodID method, jlocation bci) {
    std::lock_guard<std::mutex> guard(lock);
    for (auto& target : targets) if (target.method == method) {
        for (auto& site : target.sites) if (site.bci == bci) {
            ++counts[site.counter];
            if (site.counter == 0 && compiling++ == 0)
                check(ti->SetEventNotificationMode(JVMTI_ENABLE, JVMTI_EVENT_METHOD_EXIT, thread), "enable scoped exit");
            if ((site.counter == 1 || site.counter == 2) && --compiling == 0)
                check(ti->SetEventNotificationMode(JVMTI_DISABLE, JVMTI_EVENT_METHOD_EXIT, thread), "disable scoped exit");
        }
    }
}
static void JNICALL methodExit(jvmtiEnv*, JNIEnv*, jthread thread, jmethodID method, jboolean exceptional, jvalue) {
    if (!exceptional) return;
    std::lock_guard<std::mutex> guard(lock);
    for (auto& target : targets) if (target.method == method && !target.sites.empty() && target.sites[0].counter == 0) {
        ++counts[3];
        if (--compiling == 0)
            check(ti->SetEventNotificationMode(JVMTI_DISABLE, JVMTI_EVENT_METHOD_EXIT, thread), "disable exceptional exit");
    }
}
static void prepare(JNIEnv* env, jclass klass) {
    char* signature = nullptr;
    if (ti->GetClassSignature(klass, &signature, nullptr) != JVMTI_ERROR_NONE) return;
    std::string owner(signature);
    ti->Deallocate(reinterpret_cast<unsigned char*>(signature));
    if (owner == "Lmesh/Markers;") {
        JNINativeMethod methods[] = {{const_cast<char*>("mark"), const_cast<char*>("(Ljava/lang/String;)[J"), reinterpret_cast<void*>(mark)}};
        if (env->RegisterNatives(klass, methods, 1) != 0) valid = false;
    }
    for (auto& target : targets) {
        if (target.owner != owner || target.method) continue;
        jint cpCount = 0, cpLength = 0;
        unsigned char* cp = nullptr;
        check(ti->GetConstantPool(klass, &cpCount, &cpLength, &cp), "GetConstantPool");
        logFile << "CONSTANTPOOL " << owner << " " << cpCount << " ";
        for (int b = 0; b < cpLength; ++b) logFile << std::hex << std::setw(2) << std::setfill('0') << int(cp[b]);
        logFile << std::dec << std::endl;
        ti->Deallocate(cp);
        jint size = 0;
        jmethodID* methods = nullptr;
        check(ti->GetClassMethods(klass, &size, &methods), "GetClassMethods");
        for (int i = 0; i < size; ++i) {
            char *name = nullptr, *desc = nullptr;
            check(ti->GetMethodName(methods[i], &name, &desc, nullptr), "GetMethodName");
            bool match = name && desc && target.name == name && target.descriptor == desc;
            ti->Deallocate(reinterpret_cast<unsigned char*>(name));
            ti->Deallocate(reinterpret_cast<unsigned char*>(desc));
            if (!match) continue;
            jint length = 0;
            unsigned char* code = nullptr;
            check(ti->GetBytecodes(methods[i], &length, &code), "GetBytecodes");
            std::string hash = sha256(code, length);
            logFile << "BYTECODE " << owner << " " << target.name << " " << target.descriptor << " " << hash << " ";
            for (int b = 0; b < length; ++b) logFile << std::hex << std::setw(2) << std::setfill('0') << int(code[b]);
            logFile << std::dec << std::endl;
            ti->Deallocate(code);
            if (hash != target.hash) {
                valid = false;
                logFile << "ERROR runtime bytecode hash mismatch; no breakpoints installed" << std::endl;
                continue;
            }
            bool installed = true;
            for (auto& site : target.sites) {
                auto result = ti->SetBreakpoint(methods[i], site.bci);
                check(result, "SetBreakpoint");
                installed &= result == JVMTI_ERROR_NONE;
            }
            if (installed) target.method = methods[i];
        }
        ti->Deallocate(reinterpret_cast<unsigned char*>(methods));
    }
}
static void JNICALL classPrepare(jvmtiEnv*, JNIEnv* env, jthread, jclass klass) {
    std::lock_guard<std::mutex> guard(lock);
    prepare(env, klass);
}
static void JNICALL vmInit(jvmtiEnv*, JNIEnv* env, jthread) {
    std::lock_guard<std::mutex> guard(lock);
    jint count = 0;
    jclass* classes = nullptr;
    check(ti->GetLoadedClasses(&count, &classes), "GetLoadedClasses");
    for (int i = 0; i < count; ++i) {
        jint status = 0;
        if (ti->GetClassStatus(classes[i], &status) == JVMTI_ERROR_NONE && (status & JVMTI_CLASS_STATUS_PREPARED)) prepare(env, classes[i]);
        env->DeleteLocalRef(classes[i]);
    }
    ti->Deallocate(reinterpret_cast<unsigned char*>(classes));
}
static void JNICALL vmDeath(jvmtiEnv*, JNIEnv*) {
    std::lock_guard<std::mutex> guard(lock);
    snapshot("vm-death");
}
extern "C" JNIEXPORT jint JNICALL Agent_OnLoad(JavaVM* vm, char* options, void*) {
    if (!options || vm->GetEnv(reinterpret_cast<void**>(&ti), JVMTI_VERSION_1_2) != JNI_OK) return JNI_ERR;
    std::string args(options);
    auto split = args.find('|');
    if (split == std::string::npos) return JNI_ERR;
    std::ifstream manifest(args.substr(0, split));
    logFile.open(args.substr(split + 1));
    if (!manifest || !logFile) return JNI_ERR;
    std::string line;
    while (std::getline(manifest, line)) {
        if (line.empty() || line[0] == '#') continue;
        std::istringstream row(line);
        Target target;
        row >> target.owner >> target.name >> target.descriptor >> target.hash;
        std::string site;
        while (row >> site) {
            auto colon = site.find(':');
            if (colon == std::string::npos) return JNI_ERR;
            target.sites.push_back({std::stoll(site.substr(colon + 1)), std::stoi(site.substr(0, colon))});
        }
        if (target.hash.size() != 64 || target.sites.empty()) return JNI_ERR;
        for (auto& point : target.sites) if (point.counter < 0 || point.counter > 4) return JNI_ERR;
        targets.push_back(target);
    }
    if (targets.empty()) return JNI_ERR;
    jvmtiCapabilities capabilities{};
    capabilities.can_get_bytecodes = 1;
    capabilities.can_get_constant_pool = 1;
    capabilities.can_generate_breakpoint_events = 1;
    capabilities.can_generate_method_exit_events = 1;
    if (ti->AddCapabilities(&capabilities) != JVMTI_ERROR_NONE) return JNI_ERR;
    jvmtiEventCallbacks callbacks{};
    callbacks.ClassPrepare = classPrepare;
    callbacks.Breakpoint = breakpoint;
    callbacks.MethodExit = methodExit;
    callbacks.VMInit = vmInit;
    callbacks.VMDeath = vmDeath;
    if (ti->SetEventCallbacks(&callbacks, sizeof(callbacks)) != JVMTI_ERROR_NONE) return JNI_ERR;
    for (auto event : {JVMTI_EVENT_CLASS_PREPARE, JVMTI_EVENT_BREAKPOINT, JVMTI_EVENT_VM_INIT, JVMTI_EVENT_VM_DEATH})
        if (ti->SetEventNotificationMode(JVMTI_ENABLE, event, nullptr) != JVMTI_ERROR_NONE) return JNI_ERR;
    return JNI_OK;
}
