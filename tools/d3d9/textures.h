// Included by bridge.c. One stage, one mip level. Slot 0 means untextured.
#define SLOTS 16
#define MAX_EDGE 256
typedef struct {
    IDirect3DTexture9 iface;
    LONG refs;
    D3DSURFACE_DESC desc;
    DWORD pitch, slot;
    BOOL locked, dirty, readonly;
    BYTE pixels[];
} Image;
static IDirect3DTexture9Vtbl texops;
static Image *pool[SLOTS], *bound;
static DWORD sampled, sampler;
static DWORD bit(const Image *t) { return 1u << (t->slot-1); }
static ULONG WINAPI retain(IDirect3DTexture9 *p) { return InterlockedIncrement(&((Image*)p)->refs); }
static ULONG WINAPI drop(IDirect3DTexture9 *p) {
    Image *t=(Image*)p;
    ULONG left=InterlockedDecrement(&t->refs);
    if(!left) {
        pool[t->slot-1]=NULL;
        HeapFree(GetProcessHeap(),0,t);
    }
    return left;
}
static HRESULT WINAPI tquery(IDirect3DTexture9 *p,REFIID iid,void **out) {
    if(!out) return E_POINTER;
    *out=NULL;
    if(!IsEqualGUID(iid,&IID_IUnknown) && !IsEqualGUID(iid,&IID_IDirect3DResource9) &&
       !IsEqualGUID(iid,&IID_IDirect3DBaseTexture9) && !IsEqualGUID(iid,&IID_IDirect3DTexture9))
        return E_NOINTERFACE;
    retain(p); *out=p; return S_OK;
}
static HRESULT WINAPI parent(IDirect3DTexture9 *p,IDirect3DDevice9 **out) {
    if(!out) return D3DERR_INVALIDCALL;
    *out=&gpu; dadd(&gpu); return S_OK;
}
static DWORD WINAPI levels(IDirect3DTexture9 *p) { return 1; }
static D3DRESOURCETYPE WINAPI kind(IDirect3DTexture9 *p) { return D3DRTYPE_TEXTURE; }
static HRESULT WINAPI level(IDirect3DTexture9 *p,UINT i,D3DSURFACE_DESC *out) {
    if(i || !out) return D3DERR_INVALIDCALL;
    *out=((Image*)p)->desc; return S_OK;
}
static HRESULT WINAPI lockRect(IDirect3DTexture9 *p,UINT i,D3DLOCKED_RECT *out,const RECT *rect,DWORD mode) {
    Image *t=(Image*)p;
    if(i || !out || t->locked || (mode & ~(D3DLOCK_READONLY|D3DLOCK_DISCARD|D3DLOCK_NOSYSLOCK|
        D3DLOCK_NO_DIRTY_UPDATE))) return D3DERR_INVALIDCALL;
    UINT offset=0;
    if(rect) {
        if(rect->left<0 || rect->top<0 || rect->right<=rect->left || rect->bottom<=rect->top ||
           (UINT)rect->right>t->desc.Width || (UINT)rect->bottom>t->desc.Height ||
           (mode & D3DLOCK_DISCARD)) return D3DERR_INVALIDCALL;
        offset=rect->top*t->pitch + rect->left*(t->pitch/t->desc.Width);
    }
    t->readonly=(mode&D3DLOCK_READONLY)!=0;
    if(!t->readonly && (sampled&bit(t))) return D3DERR_INVALIDCALL;
    out->Pitch=t->pitch;
    out->pBits=t->pixels+offset;
    t->locked=TRUE; return S_OK;
}
static HRESULT WINAPI unlockRect(IDirect3DTexture9 *p,UINT i) {
    Image *t=(Image*)p;
    if(i || !t->locked) return D3DERR_INVALIDCALL;
    if(!t->readonly) t->dirty=TRUE;
    t->locked=FALSE; return S_OK;
}
static HRESULT WINAPI makeTexture(IDirect3DDevice9 *d,UINT w,UINT h,UINT mips,DWORD usage,
        D3DFORMAT fmt,D3DPOOL memory,IDirect3DTexture9 **out,HANDLE *shared) {
    if(!out) return D3DERR_INVALIDCALL;
    *out=NULL;
    if(!w || !h || w>MAX_EDGE || h>MAX_EDGE || mips!=1 || shared ||
       (usage & ~D3DUSAGE_DYNAMIC) || (memory!=D3DPOOL_MANAGED && memory!=D3DPOOL_DEFAULT) ||
       (fmt!=D3DFMT_X8R8G8B8 && fmt!=D3DFMT_A8R8G8B8 && fmt!=D3DFMT_R5G6B5))
        return D3DERR_INVALIDCALL;
    DWORD pitch=w*(fmt==D3DFMT_R5G6B5?2:4);
    for(UINT i=0;i<SLOTS;i++) if(!pool[i] && !(sampled&(1u<<i))) {
        Image *t=HeapAlloc(GetProcessHeap(),HEAP_ZERO_MEMORY,sizeof(Image)+h*pitch);
        if(!t) return E_OUTOFMEMORY;
        t->iface.lpVtbl=&texops; t->refs=1; t->slot=i+1; t->pitch=pitch; t->dirty=TRUE;
        t->desc=(D3DSURFACE_DESC){fmt,D3DRTYPE_SURFACE,usage,memory,D3DMULTISAMPLE_NONE,0,w,h};
        pool[i]=t; *out=&t->iface; return S_OK;
    }
    return D3DERR_OUTOFVIDEOMEMORY;
}
static HRESULT WINAPI texture(IDirect3DDevice9 *d,DWORD index,IDirect3DBaseTexture9 *tex) {
    if(index) return tex?D3DERR_INVALIDCALL:S_OK;
    Image *t=(Image*)tex;
    if(t && t->iface.lpVtbl!=&texops) return D3DERR_INVALIDCALL;
    if(t) retain(&t->iface);
    if(bound) drop(&bound->iface);
    bound=t;
    return S_OK;
}
static HRESULT WINAPI getTexture(IDirect3DDevice9 *d,DWORD index,IDirect3DBaseTexture9 **tex) {
    if(!tex || index) return D3DERR_INVALIDCALL;
    if(bound) retain(&bound->iface);
    *tex=(IDirect3DBaseTexture9*)bound; return S_OK;
}
static HRESULT WINAPI sampling(IDirect3DDevice9 *d,DWORD index,D3DSAMPLERSTATETYPE state,DWORD val) {
    if(index) return D3DERR_INVALIDCALL;
    DWORD mask; BOOL enabled;
    if(state==D3DSAMP_ADDRESSU || state==D3DSAMP_ADDRESSV) {
        if(val!=D3DTADDRESS_WRAP && val!=D3DTADDRESS_CLAMP) return D3DERR_INVALIDCALL;
        mask=state==D3DSAMP_ADDRESSU?64:128;
        enabled=val==D3DTADDRESS_CLAMP;
    } else if(state==D3DSAMP_MINFILTER || state==D3DSAMP_MAGFILTER) {
        if(val!=D3DTEXF_LINEAR && val!=D3DTEXF_POINT) return D3DERR_INVALIDCALL;
        mask=state==D3DSAMP_MINFILTER?256:512;
        enabled=val==D3DTEXF_LINEAR;
    } else return state==D3DSAMP_MIPFILTER && val==D3DTEXF_NONE?S_OK:D3DERR_INVALIDCALL;
    sampler=(sampler&~mask)|(enabled?mask:0);
    return S_OK;
}
static void initTextures(void) {
    defaults(&texops,sizeof(texops));
    texops.QueryInterface=tquery; texops.AddRef=retain; texops.Release=drop;
    texops.GetDevice=parent; texops.GetType=kind; texops.GetLevelCount=levels;
    texops.GetLevelDesc=level; texops.LockRect=lockRect; texops.UnlockRect=unlockRect;
    device.CreateTexture=makeTexture; device.SetTexture=texture;
    device.GetTexture=getTexture; device.SetSamplerState=sampling;
}
// Wire pixels are RGBA8. Convert only when a modified texture is first sampled.
static void upload(Image *t) {
    DWORD w=t->desc.Width,h=t->desc.Height;
    memcpy(link->data+used,&w,4); memcpy(link->data+used+4,&h,4); used+=8;
    BYTE *dst=link->data+used;
    for(UINT i=0;i<w*h;i++,dst+=4) {
        if(t->desc.Format==D3DFMT_R5G6B5) {
            WORD pixel; memcpy(&pixel,t->pixels+i*2,2);
            dst[0]=(pixel>>11)*255/31; dst[1]=((pixel>>5)&63)*255/63;
            dst[2]=(pixel&31)*255/31; dst[3]=255;
        } else {
            BYTE *src=t->pixels+i*4;
            dst[0]=src[2];dst[1]=src[1];dst[2]=src[0];
            dst[3]=t->desc.Format==D3DFMT_X8R8G8B8?255:src[3];
        }
    }
    used+=w*h*4;
    t->dirty=FALSE;
}
