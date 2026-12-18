// Single-stream D3D9 geometry. Draw calls snapshot their inputs before returning.
#define BUFFER_BYTES (8u*1024*1024)
#define BUFFER_COUNT 256
typedef struct {
    union { IDirect3DVertexBuffer9 vb; IDirect3DIndexBuffer9 ib; };
    LONG refs;
    UINT size;
    DWORD usage, layout, priority;
    D3DPOOL memory;
    BOOL locked;
    BYTE bytes[];
} Buffer;
static IDirect3DVertexBuffer9Vtbl vbOps;
static IDirect3DIndexBuffer9Vtbl ibOps;
static Buffer *stream, *elements;
static UINT streamOffset, streamStride, allocated, allocations;

static HRESULT allocateBuffer(UINT size,DWORD usage,D3DPOOL memory,DWORD layout,Buffer **out) {
    DWORD supported=D3DUSAGE_DYNAMIC|D3DUSAGE_WRITEONLY|D3DUSAGE_SOFTWAREPROCESSING|D3DUSAGE_DONOTCLIP;
    if(!size || (usage&~supported) || (memory!=D3DPOOL_DEFAULT && memory!=D3DPOOL_MANAGED) ||
       (memory==D3DPOOL_MANAGED && (usage&D3DUSAGE_DYNAMIC))) return D3DERR_INVALIDCALL;
    if(size>BUFFER_BYTES-allocated || allocations>=BUFFER_COUNT) return D3DERR_OUTOFVIDEOMEMORY;
    Buffer *b=HeapAlloc(GetProcessHeap(),HEAP_ZERO_MEMORY,sizeof(*b)+size);
    if(!b) return E_OUTOFMEMORY;
    allocated+=size; allocations++;
    b->refs=1; b->size=size; b->usage=usage; b->layout=layout; b->memory=memory;
    *out=b;
    return S_OK;
}
static ULONG bufferRelease(Buffer *b) {
    ULONG n=InterlockedDecrement(&b->refs);
    if(!n) {
        allocated-=b->size; allocations--;
        HeapFree(GetProcessHeap(),0,b);
    }
    return n;
}
static HRESULT bufferLock(Buffer *b,UINT offset,UINT size,void **out,DWORD mode) {
    if(!out) return D3DERR_INVALIDCALL;
    *out=NULL;
    DWORD dynamic=mode&(D3DLOCK_DISCARD|D3DLOCK_NOOVERWRITE);
    if(b->locked || offset>=b->size || size>b->size-offset ||
       (mode&~(D3DLOCK_READONLY|D3DLOCK_NOSYSLOCK|D3DLOCK_DISCARD|D3DLOCK_NOOVERWRITE)) ||
       (dynamic && (!(b->usage&D3DUSAGE_DYNAMIC) || (mode&D3DLOCK_READONLY))) ||
       dynamic==(D3DLOCK_DISCARD|D3DLOCK_NOOVERWRITE) ||
       ((mode&D3DLOCK_READONLY) && (b->usage&D3DUSAGE_WRITEONLY))) return D3DERR_INVALIDCALL;
    // No outstanding reader: previous draws already copied exactly what they need.
    b->locked=TRUE;
    *out=b->bytes+offset;
    return S_OK;
}

#define BUFFER_METHODS(prefix,T,iidValue,resourceType) \
static ULONG WINAPI prefix##Add(T *p) { return InterlockedIncrement(&((Buffer*)p)->refs); } \
static ULONG WINAPI prefix##Release(T *p) { return bufferRelease((Buffer*)p); } \
static HRESULT WINAPI prefix##Query(T *p,REFIID id,void **out) { \
    if(!out) return E_POINTER; \
    *out=NULL; \
    if(!IsEqualGUID(id,&IID_IUnknown) && !IsEqualGUID(id,&IID_IDirect3DResource9) && \
       !IsEqualGUID(id,&iidValue)) return E_NOINTERFACE; \
    *out=p; prefix##Add(p); return S_OK; \
} \
static HRESULT WINAPI prefix##Parent(T *p,IDirect3DDevice9 **out) { \
    if(!out) return D3DERR_INVALIDCALL; \
    *out=&gpu; dadd(&gpu); return S_OK; \
} \
static D3DRESOURCETYPE WINAPI prefix##Type(T *p) { return resourceType; } \
static DWORD WINAPI prefix##Priority(T *p) { return ((Buffer*)p)->priority; } \
static DWORD WINAPI prefix##SetPriority(T *p,DWORD v) { \
    DWORD prev=prefix##Priority(p); ((Buffer*)p)->priority=v; return prev; \
} \
static void WINAPI prefix##Preload(T *p) { (void)p; } \
static HRESULT WINAPI prefix##Lock(T *p,UINT off,UINT len,void **out,DWORD mode) { \
    return bufferLock((Buffer*)p,off,len,out,mode); \
} \
static HRESULT WINAPI prefix##Unlock(T *p) { \
    Buffer *b=(Buffer*)p; if(!b->locked) return D3DERR_INVALIDCALL; \
    b->locked=FALSE; return S_OK; \
}

BUFFER_METHODS(vb,IDirect3DVertexBuffer9,IID_IDirect3DVertexBuffer9,D3DRTYPE_VERTEXBUFFER)
BUFFER_METHODS(ib,IDirect3DIndexBuffer9,IID_IDirect3DIndexBuffer9,D3DRTYPE_INDEXBUFFER)
#undef BUFFER_METHODS

static HRESULT WINAPI vbDesc(IDirect3DVertexBuffer9 *p,D3DVERTEXBUFFER_DESC *desc) {
    Buffer *b=(Buffer*)p;
    if(!desc) return D3DERR_INVALIDCALL;
    *desc=(D3DVERTEXBUFFER_DESC){D3DFMT_VERTEXDATA,D3DRTYPE_VERTEXBUFFER,b->usage,b->memory,b->size,b->layout};
    return S_OK;
}
static HRESULT WINAPI ibDesc(IDirect3DIndexBuffer9 *p,D3DINDEXBUFFER_DESC *desc) {
    Buffer *b=(Buffer*)p;
    if(!desc) return D3DERR_INVALIDCALL;
    *desc=(D3DINDEXBUFFER_DESC){b->layout,D3DRTYPE_INDEXBUFFER,b->usage,b->memory,b->size};
    return S_OK;
}
static HRESULT WINAPI makeVB(IDirect3DDevice9 *d,UINT size,DWORD usage,DWORD layout,
                             D3DPOOL memory,IDirect3DVertexBuffer9 **out,HANDLE *shared) {
    if(!out) return D3DERR_INVALIDCALL;
    *out=NULL;
    if(shared) return D3DERR_INVALIDCALL;
    Buffer *b;
    HRESULT hr=allocateBuffer(size,usage,memory,layout,&b);
    if(SUCCEEDED(hr)) { b->vb.lpVtbl=&vbOps; *out=&b->vb; }
    return hr;
}
static HRESULT WINAPI makeIB(IDirect3DDevice9 *d,UINT size,DWORD usage,D3DFORMAT fmt,
                             D3DPOOL memory,IDirect3DIndexBuffer9 **out,HANDLE *shared) {
    if(!out) return D3DERR_INVALIDCALL;
    *out=NULL;
    if(shared || (fmt!=D3DFMT_INDEX16 && fmt!=D3DFMT_INDEX32)) return D3DERR_INVALIDCALL;
    Buffer *b;
    HRESULT hr=allocateBuffer(size,usage,memory,fmt,&b);
    if(SUCCEEDED(hr)) { b->ib.lpVtbl=&ibOps; *out=&b->ib; }
    return hr;
}
static HRESULT WINAPI setStream(IDirect3DDevice9 *d,UINT index,IDirect3DVertexBuffer9 *p,UINT off,UINT stride) {
    if(index || (p && (p->lpVtbl!=&vbOps || off>=((Buffer*)p)->size || stride>28))) return D3DERR_INVALIDCALL;
    if(p) vbAdd(p);
    if(stream) bufferRelease(stream);
    stream=(Buffer*)p; streamOffset=p?off:0; streamStride=p?stride:0;
    return S_OK;
}
static HRESULT WINAPI getStream(IDirect3DDevice9 *d,UINT index,IDirect3DVertexBuffer9 **out,UINT *off,UINT *stride) {
    if(index || !out || !off || !stride) return D3DERR_INVALIDCALL;
    *out=stream?&stream->vb:NULL; *off=streamOffset; *stride=streamStride;
    if(*out) vbAdd(*out);
    return S_OK;
}
static HRESULT WINAPI setElements(IDirect3DDevice9 *d,IDirect3DIndexBuffer9 *p) {
    if(p && p->lpVtbl!=&ibOps) return D3DERR_INVALIDCALL;
    if(p) ibAdd(p);
    if(elements) bufferRelease(elements);
    elements=(Buffer*)p;
    return S_OK;
}
static HRESULT WINAPI getElements(IDirect3DDevice9 *d,IDirect3DIndexBuffer9 **out) {
    if(!out) return D3DERR_INVALIDCALL;
    *out=elements?&elements->ib:NULL;
    if(*out) ibAdd(*out);
    return S_OK;
}
static HRESULT WINAPI getLayout(IDirect3DDevice9 *d,DWORD *out) {
    if(!out) return D3DERR_INVALIDCALL;
    *out=fvf; return S_OK;
}
static void unbindBuffers(void) {
    setStream(&gpu,0,NULL,0,0);
    setElements(&gpu,NULL);
}
static UINT vertexSize(void) {
    return ((fvf&D3DFVF_XYZRHW)?16:12)+((fvf&D3DFVF_DIFFUSE)?4:0)+((fvf&D3DFVF_TEX1)?8:0);
}
static UINT vertexCount(D3DPRIMITIVETYPE mode,UINT count) {
    if(mode<4 || mode>6 || !count || count>16000) return 0;
    return mode==D3DPT_TRIANGLELIST?3*count:count+2;
}
static const BYTE *vertices(int64_t first,UINT n) {
    if(!stream || stream->locked || !fvf || streamStride!=vertexSize() || first<0 || !n) return NULL;
    UINT available=(stream->size-streamOffset)/streamStride;
    if(first>available || n>available-first) return NULL;
    return stream->bytes+streamOffset+first*streamStride;
}
static HRESULT emit(D3DPRIMITIVETYPE mode,UINT count,const void *v,UINT stride,
                    const BYTE *indices,UINT indexSize,UINT base,UINT range,BOOL buffered);
static HRESULT WINAPI drawVB(IDirect3DDevice9 *d,D3DPRIMITIVETYPE mode,UINT first,UINT count) {
    const BYTE *v=vertices(first,vertexCount(mode,count));
    return v?emit(mode,count,v,streamStride,NULL,0,0,0,TRUE):D3DERR_INVALIDCALL;
}
static HRESULT WINAPI drawIB(IDirect3DDevice9 *d,D3DPRIMITIVETYPE mode,INT bias,UINT minIndex,
                             UINT range,UINT startIndex,UINT count) {
    UINT n=vertexCount(mode,count);
    if(!elements || elements->locked || !n || minIndex>=48000 || range>48000-minIndex)
        return D3DERR_INVALIDCALL;
    UINT step=elements->layout==D3DFMT_INDEX16?2:4;
    UINT available=elements->size/step;
    if(startIndex>available || n>available-startIndex) return D3DERR_INVALIDCALL;
    const BYTE *v=vertices((int64_t)bias+minIndex,range);
    if(!v) return D3DERR_INVALIDCALL;
    return emit(mode,count,v,streamStride,elements->bytes+startIndex*step,step,minIndex,range,TRUE);
}
#define REGISTER_BUFFER(prefix) do { \
    defaults(&prefix##Ops,sizeof(prefix##Ops)); \
    prefix##Ops.QueryInterface=prefix##Query; prefix##Ops.AddRef=prefix##Add; \
    prefix##Ops.Release=prefix##Release; prefix##Ops.GetDevice=prefix##Parent; \
    prefix##Ops.GetType=prefix##Type; prefix##Ops.GetDesc=prefix##Desc; \
    prefix##Ops.Lock=prefix##Lock; prefix##Ops.Unlock=prefix##Unlock; \
    prefix##Ops.GetPriority=prefix##Priority; prefix##Ops.SetPriority=prefix##SetPriority; \
    prefix##Ops.PreLoad=prefix##Preload; \
} while(0)
static void initBuffers(void) {
    REGISTER_BUFFER(vb); REGISTER_BUFFER(ib);
    device.CreateVertexBuffer=makeVB; device.CreateIndexBuffer=makeIB;
    device.SetStreamSource=setStream; device.GetStreamSource=getStream;
    device.SetIndices=setElements; device.GetIndices=getElements; device.GetFVF=getLayout;
    device.DrawPrimitive=drawVB; device.DrawIndexedPrimitive=drawIB;
}
#undef REGISTER_BUFFER
