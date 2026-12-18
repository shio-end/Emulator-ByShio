// Shio D3D9 subset for a private Wine session. Vertex colors and one texture stage.
// Never execute guest-supplied shaders. Android validates the stream independently.
#define COBJMACROS
#include <windows.h>
#include <d3d9.h>
#include <stdint.h>
#include <string.h>

#define CAPACITY (1024u*1024u)
typedef struct { volatile LONG ready; DWORD size; DWORD reserved[2]; BYTE data[CAPACITY]; } Link;
typedef struct { DWORD magic,width,height,color,live; } Frame;
typedef struct { DWORD count,flags,mode,binding; D3DMATRIX matrix; } Batch;
static Link *link;
static IDirect3D9Vtbl api;
static IDirect3DDevice9Vtbl device;
static IDirect3D9 factory={&api};
static IDirect3DDevice9 gpu={&device};
static DWORD fvf,width,height,flags,used,batches;
static LONG refs, devices;
static D3DMATRIX world,view,projection;
static const D3DMATRIX identity={.m={{1,0,0,0},{0,1,0,0},{0,0,1,0},{0,0,0,1}}};

static void __attribute__((noreturn)) unsupported(void) {
    if(link) InterlockedExchange(&link->ready,-1);
    ExitProcess(83);
}
static void defaults(void *table, size_t size) {
    // An unknown COM method must never return through a mismatched stdcall ABI.
    void (*stop)(void)=unsupported;
    for(size_t i=0;i<size;i+=sizeof(stop)) memcpy((BYTE*)table+i,&stop,sizeof(stop));
}
static D3DMATRIX multiply(D3DMATRIX a,D3DMATRIX b) {
    D3DMATRIX r={0};
    for(int i=0;i<4;i++) for(int j=0;j<4;j++) for(int k=0;k<4;k++)
        r.m[i][j]+=a.m[i][k]*b.m[k][j];
    return r;
}
static HRESULT WINAPI query(IDirect3D9 *self,REFIID id,void **out) {
    if(!out) return E_POINTER;
    *out=NULL;
    if(!IsEqualGUID(id,&IID_IDirect3D9) && !IsEqualGUID(id,&IID_IUnknown)) return E_NOINTERFACE;
    *out=self; InterlockedIncrement(&refs); return S_OK;
}
static HRESULT WINAPI dquery(IDirect3DDevice9 *self,REFIID id,void **out) {
    if(!out) return E_POINTER;
    *out=NULL;
    if(!IsEqualGUID(id,&IID_IDirect3DDevice9) && !IsEqualGUID(id,&IID_IUnknown)) return E_NOINTERFACE;
    *out=self; InterlockedIncrement(&devices); return S_OK;
}
static ULONG WINAPI add(IDirect3D9 *d) { return InterlockedIncrement(&refs); }
static ULONG WINAPI release(IDirect3D9 *d) { return InterlockedDecrement(&refs); }
static ULONG WINAPI dadd(IDirect3DDevice9 *d) { return InterlockedIncrement(&devices); }
#include "textures.h"
#include "buffers.h"
static ULONG WINAPI drelease(IDirect3DDevice9 *d) {
    ULONG remaining=InterlockedDecrement(&devices);
    if(!remaining) {
        unbindBuffers();
        texture(d,0,NULL);
    }
    return remaining;
}
static UINT WINAPI adapters(IDirect3D9 *d) { return 1; }
static HRESULT WINAPI display(IDirect3D9 *d,UINT adapter,D3DDISPLAYMODE *out) {
    if(adapter || !out) return D3DERR_INVALIDCALL;
    *out=(D3DDISPLAYMODE){GetSystemMetrics(SM_CXSCREEN),GetSystemMetrics(SM_CYSCREEN),60,D3DFMT_X8R8G8B8};
    return S_OK;
}
static HRESULT WINAPI caps(IDirect3D9 *d,UINT adapter,D3DDEVTYPE type,D3DCAPS9 *out) {
    if(adapter || !out) return D3DERR_INVALIDCALL;
    memset(out,0,sizeof(*out));
    out->DeviceType=type;
    out->DevCaps=D3DDEVCAPS_DRAWPRIMTLVERTEX|D3DDEVCAPS_HWTRANSFORMANDLIGHT;
    out->DevCaps2=D3DDEVCAPS2_STREAMOFFSET;
    out->MaxPrimitiveCount=16000; out->MaxVertexIndex=47999;
    out->MaxStreams=1; out->MaxStreamStride=28;
    out->MaxTextureWidth=out->MaxTextureHeight=MAX_EDGE;
    out->MaxSimultaneousTextures=out->MaxTextureBlendStages=1;
    out->TextureCaps=D3DPTEXTURECAPS_ALPHA;
    out->TextureFilterCaps=D3DPTFILTERCAPS_MINFPOINT|D3DPTFILTERCAPS_MAGFPOINT|
                           D3DPTFILTERCAPS_MINFLINEAR|D3DPTFILTERCAPS_MAGFLINEAR;
    out->TextureAddressCaps=D3DPTADDRESSCAPS_WRAP|D3DPTADDRESSCAPS_CLAMP;
    out->TextureOpCaps=D3DTEXOPCAPS_MODULATE|D3DTEXOPCAPS_SELECTARG1;
    out->PresentationIntervals=D3DPRESENT_INTERVAL_IMMEDIATE;
    return S_OK;
}
static HRESULT WINAPI dcaps(IDirect3DDevice9 *d,D3DCAPS9 *out) {
    return caps(&factory,0,D3DDEVTYPE_HAL,out);
}
static HRESULT WINAPI reset(IDirect3DDevice9 *d,D3DPRESENT_PARAMETERS *p) {
    if(!p) return D3DERR_INVALIDCALL;
    RECT rc={0};
    if(p->hDeviceWindow) GetClientRect(p->hDeviceWindow,&rc);
    width=p->BackBufferWidth?p->BackBufferWidth:(DWORD)rc.right;
    height=p->BackBufferHeight?p->BackBufferHeight:(DWORD)rc.bottom;
    if(!width || !height || width>8192 || height>8192) return D3DERR_INVALIDCALL;
    flags=4|32|(p->EnableAutoDepthStencil?2:0);
    texture(d,0,NULL);
    unbindBuffers();
    fvf=used=batches=sampled=sampler=0;
    for(int i=0;i<SLOTS;i++) if(pool[i]) pool[i]->dirty=TRUE;
    world=view=projection=identity;
    return S_OK;
}
static HRESULT WINAPI create(IDirect3D9 *d,UINT adapter,D3DDEVTYPE type,HWND hwnd,DWORD behavior,
                             D3DPRESENT_PARAMETERS *p,IDirect3DDevice9 **out) {
    if(adapter || devices || !out || !p) return D3DERR_INVALIDCALL;
    if(!p->hDeviceWindow) p->hDeviceWindow=hwnd;
    if(FAILED(reset(&gpu,p))) return D3DERR_INVALIDCALL;
    devices=1; *out=&gpu;
    if(p->hDeviceWindow) { SetForegroundWindow(p->hDeviceWindow); SetFocus(p->hDeviceWindow); }
    return D3D_OK;
}
static HRESULT WINAPI ok(IDirect3DDevice9 *d) { return S_OK; }
static HRESULT WINAPI setfvf(IDirect3DDevice9 *d,DWORD value) {
    DWORD layout=value&~(D3DFVF_DIFFUSE|D3DFVF_TEX1);
    if((layout!=D3DFVF_XYZ && layout!=D3DFVF_XYZRHW) ||
       !(value&(D3DFVF_DIFFUSE|D3DFVF_TEX1))) unsupported();
    fvf=value; return S_OK;
}
static HRESULT WINAPI transform(IDirect3DDevice9 *d,D3DTRANSFORMSTATETYPE state,const D3DMATRIX *m) {
    if(!m) return D3DERR_INVALIDCALL;
    if(state==D3DTS_WORLD) world=*m;
    else if(state==D3DTS_VIEW) view=*m;
    else if(state==D3DTS_PROJECTION) projection=*m;
    else return D3DERR_INVALIDCALL;
    return S_OK;
}
static HRESULT WINAPI render(IDirect3DDevice9 *d,D3DRENDERSTATETYPE state,DWORD v) {
    switch(state) {
        case D3DRS_ZENABLE: flags=(flags&~2u)|(v?2:0); break;
        case D3DRS_ZWRITEENABLE: flags=(flags&~4u)|(v?4:0); break;
        case D3DRS_ALPHABLENDENABLE: flags=(flags&~8u)|(v?8:0); break;
        case D3DRS_CULLMODE: flags=(flags&~48u)|(v==D3DCULL_CW?16:v==D3DCULL_CCW?32:0); break;
        case D3DRS_LIGHTING: if(v) unsupported(); break;
        case D3DRS_SRCBLEND: if(v!=D3DBLEND_SRCALPHA) unsupported(); break;
        case D3DRS_DESTBLEND: if(v!=D3DBLEND_INVSRCALPHA) unsupported(); break;
        case D3DRS_ZFUNC: if(v!=D3DCMP_LESSEQUAL) unsupported(); break;
        default: return D3DERR_INVALIDCALL;
    }
    return S_OK;
}
static HRESULT WINAPI stage(IDirect3DDevice9 *d,DWORD index,D3DTEXTURESTAGESTATETYPE state,DWORD val) {
    if(val==D3DTOP_DISABLE && (state==D3DTSS_COLOROP || state==D3DTSS_ALPHAOP)) return S_OK;
    if(index) return D3DERR_INVALIDCALL;
    if(state==D3DTSS_COLOROP && (val==D3DTOP_SELECTARG1 || val==D3DTOP_MODULATE)) {
        sampler=(sampler&~1024u)|(val==D3DTOP_SELECTARG1?1024:0); return S_OK;
    }
    if(state==D3DTSS_ALPHAOP && (val==D3DTOP_SELECTARG1 || val==D3DTOP_MODULATE)) {
        sampler=(sampler&~2048u)|(val==D3DTOP_MODULATE?2048:0); return S_OK;
    }
    if((state==D3DTSS_COLORARG1 || state==D3DTSS_ALPHAARG1) && val==D3DTA_TEXTURE) return S_OK;
    if((state==D3DTSS_COLORARG2 || state==D3DTSS_ALPHAARG2) &&
       (val==D3DTA_DIFFUSE || val==D3DTA_CURRENT)) return S_OK;
    if(state==D3DTSS_COLORARG1 && val==D3DTA_DIFFUSE && !bound) return S_OK;
    return D3DERR_INVALIDCALL;
}
static void start(void) {
    if(used) return;
    while(InterlockedCompareExchange(&link->ready,0,0)!=0) Sleep(4);
    Frame header={0x39474853,width,height,0xff000000,0};
    memcpy(link->data,&header,sizeof(header));
    used=sizeof(header); batches=0;
}
static HRESULT WINAPI clear(IDirect3DDevice9 *d,DWORD count,const D3DRECT *rect,DWORD mask,
                            D3DCOLOR color,float z,DWORD stencil) {
    if(count || batches || z!=1.f) return D3DERR_INVALIDCALL;
    start();
    if(mask&D3DCLEAR_TARGET) memcpy(link->data+12,&color,4);
    return S_OK;
}
static DWORD readIndex(const BYTE *src,UINT step) {
    DWORD index=0;
    memcpy(&index,src,step);
    return index;
}
static HRESULT emit(D3DPRIMITIVETYPE mode,UINT count,const void *v,UINT stride,
                    const BYTE *indices,UINT indexSize,UINT base,UINT range,BOOL buffered) {
    if(!v || !count || !fvf) return D3DERR_INVALIDCALL;
    BOOL flat=(fvf&D3DFVF_XYZRHW)!=0;
    BOOL uv=(fvf&D3DFVF_TEX1)!=0;
    BOOL color=(fvf&D3DFVF_DIFFUSE)!=0;
    UINT n=vertexCount(mode,count);
    if(!n || stride!=vertexSize() || (bound && !uv) || (bound && bound->locked))
        return D3DERR_INVALIDCALL;
    // A buffer draw points at MinVertexIndex including BaseVertexIndex. UP points at zero.
    UINT first=0, span=0;
    UINT size=stride*n;
    UINT padded=(n*2+3)&~3u;
    if(indices) {
        DWORD lo=UINT32_MAX,hi=0;
        for(UINT i=0;i<n;i++) {
            DWORD idx=readIndex(indices+i*indexSize,indexSize);
            if(idx<base || idx-base>=range) return D3DERR_INVALIDCALL;
            if(idx<lo) lo=idx;
            if(idx>hi) hi=idx;
        }
        // Keep dense meshes indexed, but expand sparse draws if that saves bytes.
        UINT compact=4+(hi-lo+1)*stride+padded;
        if(buffered && compact<size) {
            first=lo; span=hi-lo+1; size=compact;
        }
    }
    UINT extra=bound && bound->dirty ? 8+bound->desc.Width*bound->desc.Height*4 : 0;
    start();
    if(batches>=512 || used+sizeof(Batch)+extra+size>CAPACITY) return D3DERR_INVALIDCALL;
    ++batches;
    DWORD format=flags|(flat?1:0)|(uv?64:0)|(color?0:128)|(span?256:0);
    DWORD binding=bound?(bound->slot|sampler|(extra?32:0)):0;
    Batch batch={n,format,mode,binding,flat?identity:multiply(multiply(world,view),projection)};
    memcpy(link->data+used,&batch,sizeof(batch)); used+=sizeof(batch);
    if(bound) {
        sampled|=bit(bound);
        if(extra) upload(bound);
    }
    if(!indices) {
        memcpy(link->data+used,v,size); used+=size;
    } else if(span) {
        memcpy(link->data+used,&span,4); used+=4;
        memcpy(link->data+used,(const BYTE*)v+(first-base)*stride,span*stride); used+=span*stride;
        for(UINT i=0;i<n;i++) {
            WORD local=(WORD)(readIndex(indices+i*indexSize,indexSize)-first);
            memcpy(link->data+used+i*2,&local,2);
        }
        if(n&1) memset(link->data+used+n*2,0,2);
        used+=padded;
    } else {
        for(UINT i=0;i<n;i++) {
            DWORD idx=readIndex(indices+i*indexSize,indexSize);
            if(idx<base || idx-base>=range) unsupported();
            memcpy(link->data+used,(const BYTE*)v+(idx-(buffered?base:0))*stride,stride);
            used+=stride;
        }
    }
    return S_OK;
}
static HRESULT WINAPI draw(IDirect3DDevice9 *d,D3DPRIMITIVETYPE mode,UINT count,const void *v,UINT stride) {
    HRESULT hr=emit(mode,count,v,stride,NULL,0,0,0,FALSE);
    setStream(d,0,NULL,0,0);
    return hr;
}
static HRESULT WINAPI indexed(IDirect3DDevice9 *d,D3DPRIMITIVETYPE mode,UINT base,UINT range,
        UINT count,const void *indices,D3DFORMAT fmt,const void *v,UINT stride) {
    if(!indices || !range || base>=48000 || range>48000-base ||
       (fmt!=D3DFMT_INDEX16 && fmt!=D3DFMT_INDEX32)) return D3DERR_INVALIDCALL;
    HRESULT hr=emit(mode,count,v,stride,indices,fmt==D3DFMT_INDEX16?2:4,base,range,FALSE);
    unbindBuffers();
    return hr;
}
static HRESULT WINAPI present(IDirect3DDevice9 *d,const RECT *src,const RECT *dst,HWND window,const RGNDATA *dirty) {
    if(src || dst || dirty) return D3DERR_INVALIDCALL;
    start();
    DWORD live=sampled;
    for(UINT i=0;i<SLOTS;i++) if(pool[i] && !pool[i]->dirty) live|=1u<<i;
    memcpy(link->data+16,&live,4);
    sampled=0;
    link->size=used;
    InterlockedExchange(&link->ready,1);
    used=0; batches=0;
    return D3D_OK;
}
__declspec(dllexport) IDirect3D9 * WINAPI Direct3DCreate9(UINT sdk) {
    if(!link) {
        WCHAR path[MAX_PATH];
        DWORD n=GetEnvironmentVariableW(L"SHIO_D3D9_MAP",path,MAX_PATH);
        if(!n || n>=MAX_PATH) return NULL;
        HANDLE file=CreateFileW(path,GENERIC_READ|GENERIC_WRITE,FILE_SHARE_READ|FILE_SHARE_WRITE,
                                NULL,OPEN_EXISTING,0,NULL);
        if(file==INVALID_HANDLE_VALUE) return NULL;
        HANDLE map=CreateFileMappingW(file,NULL,PAGE_READWRITE,0,sizeof(Link),NULL);
        CloseHandle(file);
        if(!map) return NULL;
        link=MapViewOfFile(map,FILE_MAP_ALL_ACCESS,0,0,sizeof(Link));
        CloseHandle(map);
        if(!link) return NULL;
        defaults(&api,sizeof(api)); defaults(&device,sizeof(device));
        api.QueryInterface=query; api.AddRef=add; api.Release=release;
        api.GetAdapterCount=adapters; api.GetAdapterDisplayMode=display;
        api.GetDeviceCaps=caps; api.CreateDevice=create;
        device.QueryInterface=dquery; device.AddRef=dadd; device.Release=drelease;
        device.GetDeviceCaps=dcaps; device.Reset=reset;
        device.TestCooperativeLevel=ok; device.BeginScene=ok; device.EndScene=ok;
        device.Clear=clear; device.Present=present; device.SetRenderState=render;
        device.SetTransform=transform; device.SetFVF=setfvf; device.DrawPrimitiveUP=draw;
        device.SetTextureStageState=stage; device.DrawIndexedPrimitiveUP=indexed;
        initTextures();
        initBuffers();
    }
    add(&factory); return &factory;
}
