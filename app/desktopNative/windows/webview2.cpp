// Shows mails with WebView2, the browser engine built into Windows. See WebView2.kt for the Kotlin side.
#include <windows.h>
#include <jawt_md.h>
#include <shlwapi.h>
#include <wrl.h>
#include <future>
#include <string>
#include <thread>
#include "WebView2.h"
#include "WebView2EnvironmentOptions.h"

using Microsoft::WRL::Callback;
using Microsoft::WRL::ComPtr;

namespace {

JavaVM* java;
jclass kotlinClass;
std::wstring dataFolder;
HWND parking; // A hidden window that holds the views no mail uses.

enum Message { CREATE = WM_APP, SHOW, RESIZE, MOVE_TO, CAPTURE };

struct Page { std::string html; bool online; };

/** One web view and the window it's in. Used only on the WebView2 thread, which has the message loop it needs. */
struct View {
    HWND window = nullptr;
    ComPtr<ICoreWebView2Environment> environment;
    ComPtr<ICoreWebView2Controller> controller;
    ComPtr<ICoreWebView2> web;
    std::string html;
    std::wstring address;
    bool online = false;
    int pages = 0;
    int opening = 0; // Tells an old answer from Windows from the one that's waited for.

    /** Calls a function of the Kotlin object WebView2. */
    void tell(const char* function, const std::wstring& text) {
        JNIEnv* env;
        if (java->AttachCurrentThreadAsDaemon((void**)&env, nullptr) != JNI_OK) return;
        jstring value = env->NewString((const jchar*)text.data(), (jsize)text.size());
        env->CallStaticVoidMethod(kotlinClass, env->GetStaticMethodID(kotlinClass, function, "(JLjava/lang/String;)V"), (jlong)this, value);
        env->ExceptionClear();
        env->DeleteLocalRef(value);
    }

    /** Gives Kotlin a picture of what's showing, or an empty one if there's none. */
    void capture() {
        ComPtr<IStream> stream;
        stream.Attach(SHCreateMemStream(nullptr, 0));
        auto done = [=] {
            JNIEnv* env;
            if (java->AttachCurrentThreadAsDaemon((void**)&env, nullptr) != JNI_OK) return S_OK;
            STATSTG about{};
            stream->Stat(&about, STATFLAG_NONAME);
            std::string png(about.cbSize.LowPart, 0);
            stream->Seek({}, STREAM_SEEK_SET, nullptr);
            stream->Read(&png[0], (ULONG)png.size(), nullptr);
            jbyteArray value = env->NewByteArray((jsize)png.size());
            env->SetByteArrayRegion(value, 0, (jsize)png.size(), (jbyte*)&png[0]);
            env->CallStaticVoidMethod(kotlinClass, env->GetStaticMethodID(kotlinClass, "onPicture", "(J[B)V"), (jlong)this, value);
            env->ExceptionClear();
            env->DeleteLocalRef(value);
            return S_OK;
        };
        if (!web || FAILED(web->CapturePreview(COREWEBVIEW2_CAPTURE_PREVIEW_IMAGE_FORMAT_PNG, stream.Get(),
            Callback<ICoreWebView2CapturePreviewCompletedHandler>([=](HRESULT) { return done(); }).Get()))) done();
    }

    void close() {
        opening++;
        if (controller) controller->Close();
        controller.Reset(); web.Reset(); environment.Reset();
    }

    void failed(HRESULT result) { close(); tell("onFailed", std::to_wstring(result)); }

    void show(Page page) {
        html = std::move(page.html);
        // Whether it can reach the internet is decided when the engine starts, so a change needs another one.
        if (web && online != page.online) close();
        online = page.online;
        if (web) navigate(); else open();
    }

    /** Pages given to WebView2 as text stay in its memory, in the history. So it asks for this address instead. */
    void navigate() {
        address = L"https://mail.invalid/" + std::to_wstring(++pages);
        web->Navigate(address.c_str());
    }

    void open() {
        int current = ++opening;
        auto options = Microsoft::WRL::Make<CoreWebView2EnvironmentOptions>();
        std::wstring arguments = L"--disable-gpu --disable-software-rasterizer"; // about 30 MB less memory
        // Sends everything to an address where nothing answers. Blocking requests isn't enough: the engine also
        // connects to servers ahead of time, which tells the sender that the mail was opened.
        if (!online) arguments += L" --proxy-server=127.0.0.1:9 --proxy-bypass-list=<-loopback>";
        options->put_AdditionalBrowserArguments(arguments.c_str());
        HRESULT started = CreateCoreWebView2EnvironmentWithOptions(
            nullptr, (dataFolder + (online ? L"-online" : L"")).c_str(), options.Get(),
            Callback<ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler>([=](HRESULT result, ICoreWebView2Environment* made) {
                if (current != opening) return S_OK;
                if (FAILED(result)) { failed(result); return S_OK; }
                environment = made;
                ComPtr<ICoreWebView2Environment10> privately;
                ComPtr<ICoreWebView2ControllerOptions> controllerOptions;
                result = environment.As(&privately);
                if (SUCCEEDED(result)) result = privately->CreateCoreWebView2ControllerOptions(&controllerOptions);
                if (SUCCEEDED(result)) result = controllerOptions->put_IsInPrivateModeEnabled(TRUE); // No mail on the disk.
                if (SUCCEEDED(result)) result = privately->CreateCoreWebView2ControllerWithOptions(window, controllerOptions.Get(),
                    Callback<ICoreWebView2CreateCoreWebView2ControllerCompletedHandler>([=](HRESULT result, ICoreWebView2Controller* made) {
                        if (current != opening) { if (made) made->Close(); return S_OK; }
                        if (SUCCEEDED(result)) { controller = made; result = controller->get_CoreWebView2(&web); }
                        if (SUCCEEDED(result)) result = protect();
                        if (FAILED(result)) { failed(result); return S_OK; }
                        resize();
                        navigate();
                        return S_OK;
                    }).Get());
                if (FAILED(result)) failed(result);
                return S_OK;
            }).Get());
        if (FAILED(started)) failed(started);
    }

    /** Turns off what a mail doesn't need, and keeps the view on the mail. Fails if any of it can't be turned off. */
    HRESULT protect() {
        ComPtr<ICoreWebView2Settings> settings;
        ComPtr<ICoreWebView2Settings8> settings8;
        ComPtr<ICoreWebView2Controller4> controller4;
        ComPtr<ICoreWebView2_4> web4;
        EventRegistrationToken token;
        HRESULT result = web->get_Settings(&settings);
        auto then = [&](auto step) { if (SUCCEEDED(result)) result = step(); };
        then([&] { return settings.As(&settings8); });
        then([&] { return controller.As(&controller4); });
        then([&] { return web.As(&web4); });
        then([&] { return settings->put_IsScriptEnabled(FALSE); });
        then([&] { return settings->put_AreDevToolsEnabled(FALSE); });
        then([&] { return settings->put_AreDefaultContextMenusEnabled(FALSE); }); // It offers to open pictures and links here.
        then([&] { return settings->put_AreDefaultScriptDialogsEnabled(FALSE); });
        then([&] { return settings->put_AreHostObjectsAllowed(FALSE); });
        then([&] { return settings->put_IsWebMessageEnabled(FALSE); });
        then([&] { return settings->put_IsStatusBarEnabled(FALSE); });
        then([&] { return settings8->put_AreBrowserAcceleratorKeysEnabled(FALSE); }); // Reload, print, save as.
        then([&] { return settings8->put_IsReputationCheckingRequired(FALSE); }); // Would tell Microsoft about the links.
        then([&] { return controller4->put_AllowExternalDrop(FALSE); });
        then([&] {
            return web->add_NavigationStarting(Callback<ICoreWebView2NavigationStartingEventHandler>([=](ICoreWebView2*, ICoreWebView2NavigationStartingEventArgs* event) {
                LPWSTR uri = nullptr;
                event->get_Uri(&uri);
                return leave(uri, event, [=] { return event->put_Cancel(TRUE); });
            }).Get(), &token);
        });
        then([&] {
            return web->add_NewWindowRequested(Callback<ICoreWebView2NewWindowRequestedEventHandler>([=](ICoreWebView2*, ICoreWebView2NewWindowRequestedEventArgs* event) {
                LPWSTR uri = nullptr;
                event->get_Uri(&uri);
                return leave(uri, event, [=] { return event->put_Handled(TRUE); });
            }).Get(), &token);
        });
        then([&] {
            return web4->add_DownloadStarting(Callback<ICoreWebView2DownloadStartingEventHandler>([](ICoreWebView2*, ICoreWebView2DownloadStartingEventArgs* event) {
                return event->put_Cancel(TRUE);
            }).Get(), &token);
        });
        then([&] { return web->AddWebResourceRequestedFilter(L"*", COREWEBVIEW2_WEB_RESOURCE_CONTEXT_ALL); });
        then([&] {
            return web->add_WebResourceRequested(Callback<ICoreWebView2WebResourceRequestedEventHandler>([=](ICoreWebView2*, ICoreWebView2WebResourceRequestedEventArgs* event) {
                return answer(event);
            }).Get(), &token);
        });
        then([&] {
            return web->add_ProcessFailed(Callback<ICoreWebView2ProcessFailedEventHandler>([=](ICoreWebView2*, ICoreWebView2ProcessFailedEventArgs* event) {
                COREWEBVIEW2_PROCESS_FAILED_KIND kind;
                event->get_ProcessFailedKind(&kind);
                if (kind == COREWEBVIEW2_PROCESS_FAILED_KIND_BROWSER_PROCESS_EXITED || kind == COREWEBVIEW2_PROCESS_FAILED_KIND_RENDER_PROCESS_EXITED) failed(E_ABORT);
                return S_OK;
            }).Get(), &token);
        });
        return result;
    }

    /** Stops every page except the mail from opening here. Only a click hands the link out: a mail can't open one by itself. */
    template <class Event, class Stop> HRESULT leave(LPWSTR uri, Event* event, Stop stop) {
        std::wstring url = uri ? uri : L"";
        CoTaskMemFree(uri);
        if (url == address) return S_OK;
        BOOL clicked = FALSE;
        event->get_IsUserInitiated(&clicked);
        HRESULT result = stop();
        if (clicked) tell("onLink", url);
        return result;
    }

    /** Hands over the mail. Everything else is refused, except when remote content is allowed; the page's policy says from where. */
    HRESULT answer(ICoreWebView2WebResourceRequestedEventArgs* event) {
        ComPtr<ICoreWebView2WebResourceRequest> request;
        ComPtr<ICoreWebView2WebResourceResponse> response;
        COREWEBVIEW2_WEB_RESOURCE_CONTEXT kind = COREWEBVIEW2_WEB_RESOURCE_CONTEXT_DOCUMENT;
        LPWSTR uri = nullptr;
        event->get_ResourceContext(&kind);
        event->get_Request(&request);
        request->get_Uri(&uri);
        std::wstring url = uri ? uri : L"";
        CoTaskMemFree(uri);
        if (url == address) {
            ComPtr<IStream> body;
            body.Attach(SHCreateMemStream((const BYTE*)html.data(), (UINT)html.size()));
            environment->CreateWebResourceResponse(body.Get(), 200, L"OK", L"Content-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer", &response);
        } else if (!online || kind == COREWEBVIEW2_WEB_RESOURCE_CONTEXT_DOCUMENT || url.rfind(L"https://mail.invalid/", 0) == 0) {
            // Other pages are refused even then: WebView2 asks for a clicked link before `leave` stops it, which would tell the site.
            environment->CreateWebResourceResponse(nullptr, 403, L"Blocked", L"", &response);
        } else return S_OK;
        return event->put_Response(response.Get());
    }

    void resize() {
        RECT area;
        GetClientRect(window, &area);
        if (!controller) return;
        controller->put_IsVisible(GetParent(window) != parking); // One made while parked would stay hidden when a mail uses it.
        controller->put_Bounds(area);
    }
};

LRESULT CALLBACK onMessage(HWND window, UINT message, WPARAM w, LPARAM l) {
    auto view = (View*)GetWindowLongPtrW(window, GWLP_USERDATA);
    switch (message) {
        case CREATE: { // Sent to the parking window.
            auto made = new View;
            made->window = CreateWindowExW(0, L"SulkuMailWebView", L"", WS_CHILD | WS_VISIBLE, 0, 0, 800, 600, parking, nullptr, GetModuleHandleW(nullptr), nullptr);
            SetWindowLongPtrW(made->window, GWLP_USERDATA, (LONG_PTR)made);
            return (LRESULT)made;
        }
        case SHOW: { std::unique_ptr<Page> page((Page*)l); if (view) view->show(std::move(*page)); return 0; }
        case CAPTURE: if (view) view->capture(); return 0;
        case MOVE_TO: SetParent(window, l ? (HWND)l : parking); [[fallthrough]];
        case RESIZE: {
            RECT area;
            GetClientRect(GetParent(window), &area);
            if (GetParent(window) != parking) SetWindowPos(window, HWND_TOP, 0, 0, area.right, area.bottom, 0);
            if (view) view->resize();
            return 0;
        }
    }
    return DefWindowProcW(window, message, w, l);
}

void run(std::promise<void> ready) {
    CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
    WNDCLASSW type{};
    type.lpfnWndProc = onMessage;
    type.hInstance = GetModuleHandleW(nullptr);
    type.lpszClassName = L"SulkuMailWebView";
    RegisterClassW(&type);
    parking = CreateWindowExW(WS_EX_TOOLWINDOW, L"SulkuMailWebView", L"", WS_POPUP, 0, 0, 800, 600, nullptr, nullptr, type.hInstance, nullptr);
    ready.set_value();
    MSG message;
    while (GetMessageW(&message, nullptr, 0, 0) > 0) { TranslateMessage(&message); DispatchMessageW(&message); }
}

std::wstring text(JNIEnv* env, jstring value) {
    const jchar* characters = env->GetStringChars(value, nullptr);
    std::wstring result((const wchar_t*)characters, env->GetStringLength(value));
    env->ReleaseStringChars(value, characters);
    return result;
}

/** The native window of an AWT component, or null if it has none. */
HWND windowOf(JNIEnv* env, jobject component) {
    JAWT awt{};
    awt.version = JAWT_VERSION_9;
    if (!JAWT_GetAWT(env, &awt)) return nullptr;
    HWND window = nullptr;
    if (JAWT_DrawingSurface* surface = awt.GetDrawingSurface(env, component)) {
        if (!(surface->Lock(surface) & JAWT_LOCK_ERROR)) {
            if (JAWT_DrawingSurfaceInfo* info = surface->GetDrawingSurfaceInfo(surface)) {
                window = ((JAWT_Win32DrawingSurfaceInfo*)info->platformInfo)->hwnd;
                surface->FreeDrawingSurfaceInfo(info);
            }
            surface->Unlock(surface);
        }
        awt.FreeDrawingSurface(surface);
    }
    return window;
}

}

#define KOTLIN(type, name) extern "C" JNIEXPORT type JNICALL Java_fi_sulku_sulkumail_components_WebView2_##name

KOTLIN(void, start)(JNIEnv* env, jclass type, jstring folder) {
    env->GetJavaVM(&java);
    kotlinClass = (jclass)env->NewGlobalRef(type);
    dataFolder = text(env, folder);
    std::promise<void> ready;
    auto isReady = ready.get_future();
    std::thread(run, std::move(ready)).detach();
    isReady.wait();
}

KOTLIN(jlong, create)(JNIEnv*, jclass) { return (jlong)SendMessageW(parking, CREATE, 0, 0); }

KOTLIN(void, show)(JNIEnv* env, jclass, jlong view, jbyteArray html, jboolean online) {
    auto page = new Page{std::string(env->GetArrayLength(html), 0), online == JNI_TRUE};
    env->GetByteArrayRegion(html, 0, (jsize)page->html.size(), (jbyte*)&page->html[0]);
    PostMessageW(((View*)view)->window, SHOW, 0, (LPARAM)page);
}

/** Moves the view into [component], or out of sight if it's null. Waits for it, as AWT may be about to close the component. */
KOTLIN(void, moveTo)(JNIEnv* env, jclass, jlong view, jobject component) {
    SendMessageW(((View*)view)->window, MOVE_TO, 0, (LPARAM)(component ? windowOf(env, component) : nullptr));
}

KOTLIN(void, resize)(JNIEnv*, jclass, jlong view) { PostMessageW(((View*)view)->window, RESIZE, 0, 0); }

KOTLIN(void, capture)(JNIEnv*, jclass, jlong view) { PostMessageW(((View*)view)->window, CAPTURE, 0, 0); }
