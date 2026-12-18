// Uses the Win32 test fixture and real D3D9 COM interfaces from test_texture.c.
typedef struct { float x,y,z; DWORD diffuse; } Position;
#define VERTEX_FORMAT (D3DFVF_XYZ|D3DFVF_DIFFUSE)
#define VB_NEW(n,usage,mem,out) CMD(CreateVertexBuffer,n,usage,VERTEX_FORMAT,mem,out,NULL)
#define VB_LOCK(v,o,n,p,flags) IDirect3DVertexBuffer9_Lock(v,o,n,p,flags)
#define VB_FREE(v) IDirect3DVertexBuffer9_Release(v)
#define IB_FREE(i) IDirect3DIndexBuffer9_Release(i)

static void limits(void) {
    IDirect3DVertexBuffer9 *v[257];
    IDirect3DIndexBuffer9 *i=NULL;
    CHECK(FAILED(VB_NEW(0,0,D3DPOOL_MANAGED,v)));
    CHECK(FAILED(VB_NEW(64,D3DUSAGE_DYNAMIC,D3DPOOL_MANAGED,v)));
    CHECK(FAILED(CMD(CreateIndexBuffer,16,0,D3DFMT_A8R8G8B8,D3DPOOL_DEFAULT,&i,NULL)));
    CHECK(VB_NEW(UINT_MAX,0,D3DPOOL_MANAGED,v)==D3DERR_OUTOFVIDEOMEMORY);
    CHECK(SUCCEEDED(VB_NEW(8*1024*1024,0,D3DPOOL_MANAGED,v)));
    CHECK(CMD(CreateIndexBuffer,2,0,D3DFMT_INDEX16,D3DPOOL_MANAGED,&i,NULL)==D3DERR_OUTOFVIDEOMEMORY);
    CHECK(VB_FREE(v[0])==0);
    for(UINT k=0;k<256;k++) CHECK(SUCCEEDED(VB_NEW(16,0,D3DPOOL_MANAGED,&v[k])));
    CHECK(VB_NEW(16,0,D3DPOOL_MANAGED,&v[256])==D3DERR_OUTOFVIDEOMEMORY);
    for(UINT k=0;k<256;k++) CHECK(VB_FREE(v[k])==0);
}

static void expectUnbound(void) {
    IDirect3DVertexBuffer9 *v;
    IDirect3DIndexBuffer9 *ib;
    UINT offset,stride;
    CHECK(SUCCEEDED(CMD(GetStreamSource,0,&v,&offset,&stride)) && !v && !offset && !stride);
    CHECK(SUCCEEDED(CMD(GetIndices,&ib)) && !ib);
}

static void bufferTest(UINT step,D3DPRESENT_PARAMETERS *params) {
    IDirect3DVertexBuffer9 *v,*vCopy;
    IDirect3DIndexBuffer9 *ib,*ibCopy;
    D3DFORMAT format=step==2?D3DFMT_INDEX16:D3DFMT_INDEX32;
    UINT offset=16, stride=sizeof(Position), size=offset+6*stride;
    CHECK(SUCCEEDED(VB_NEW(size,D3DUSAGE_DYNAMIC,D3DPOOL_DEFAULT,&v)));
    CHECK(SUCCEEDED(CMD(CreateIndexBuffer,step*7,0,format,D3DPOOL_MANAGED,&ib,NULL)));
    D3DVERTEXBUFFER_DESC desc;
    D3DINDEXBUFFER_DESC idx;
    CHECK(SUCCEEDED(IDirect3DVertexBuffer9_GetDesc(v,&desc)));
    CHECK(desc.FVF==VERTEX_FORMAT && desc.Size==size && desc.Usage==D3DUSAGE_DYNAMIC);
    CHECK(SUCCEEDED(IDirect3DIndexBuffer9_GetDesc(ib,&idx)));
    CHECK(idx.Size==step*7 && idx.Format==format);
    CHECK(SUCCEEDED(CMD(SetFVF,VERTEX_FORMAT)));
    CHECK(FAILED(CMD(SetStreamSource,1,v,0,stride)));
    CHECK(FAILED(CMD(SetStreamSource,0,v,size,stride)));
    CHECK(SUCCEEDED(CMD(SetStreamSource,0,v,offset,stride)));
    CHECK(SUCCEEDED(CMD(SetIndices,ib)));
    UINT off,pitch;
    CHECK(SUCCEEDED(CMD(GetStreamSource,0,&vCopy,&off,&pitch)));
    CHECK(vCopy==v && off==offset && pitch==stride && VB_FREE(vCopy)==2);
    CHECK(SUCCEEDED(CMD(GetIndices,&ibCopy)) && ibCopy==ib && IB_FREE(ibCopy)==2);
    void *dst;
    CHECK(FAILED(VB_LOCK(v,UINT_MAX,1,&dst,0)));
    CHECK(FAILED(VB_LOCK(v,1,UINT_MAX,&dst,0)));
    CHECK(FAILED(VB_LOCK(v,0,0,&dst,D3DLOCK_READONLY|D3DLOCK_DISCARD)));
    CHECK(SUCCEEDED(VB_LOCK(v,offset,0,&dst,D3DLOCK_DISCARD)));
    Position data[6]={{0}};
    for(UINT j=0;j<6;j++) data[j].x=(float)j;
    memcpy(dst,data,sizeof(data));
    CHECK(FAILED(CMD(DrawPrimitive,D3DPT_TRIANGLELIST,0,1)));
    CHECK(FAILED(VB_LOCK(v,0,0,&dst,0)));
    CHECK(SUCCEEDED(IDirect3DVertexBuffer9_Unlock(v)));
    CHECK(FAILED(IDirect3DVertexBuffer9_Unlock(v)));
    CHECK(FAILED(IDirect3DIndexBuffer9_Lock(ib,0,0,&dst,D3DLOCK_NOOVERWRITE)));
    CHECK(SUCCEEDED(IDirect3DIndexBuffer9_Lock(ib,0,0,&dst,0)));
    DWORD input[]={65535,7,8,9,7,9,10};
    for(UINT j=0;j<7;j++) memcpy((BYTE*)dst+j*step,&input[j],step);
    CHECK(FAILED(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,-6,7,4,1,2)));
    CHECK(SUCCEEDED(IDirect3DIndexBuffer9_Unlock(ib)));
    CHECK(FAILED(CMD(DrawPrimitive,D3DPT_TRIANGLELIST,UINT_MAX,1)));
    CHECK(FAILED(CMD(DrawPrimitive,D3DPT_TRIANGLELIST,4,1)));
    CHECK(FAILED(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,-6,7,4,0,2)));
    CHECK(FAILED(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,-8,7,4,1,2)));
    CHECK(FAILED(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,INT_MAX,7,4,1,2)));
    CHECK(FAILED(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,-6,7,3,1,2)));
    CHECK(FAILED(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,-6,7,4,UINT_MAX,2)));
    CHECK(SUCCEEDED(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,-6,7,4,1,2)));
    CHECK(SUCCEEDED(VB_LOCK(v,offset+stride,stride,&dst,D3DLOCK_NOOVERWRITE)));
    ((Position*)dst)->x=11.f;
    CHECK(SUCCEEDED(IDirect3DVertexBuffer9_Unlock(v)));
    CHECK(SUCCEEDED(CMD(Present,NULL,NULL,NULL,NULL)));
    DWORD *f=map+4;
    WORD local[]={0,1,2,0,2,3};
    CHECK(map[0]==1 && map[1]==180 && (f[6]&256) && f[25]==4);
    CHECK(!memcmp(f+26,data+1,4*stride) && !memcmp(f+42,local,sizeof(local)));
    map[0]=0;
    // An odd number of indices must leave the next batch four-byte aligned.
    CHECK(SUCCEEDED(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLESTRIP,-6,7,4,1,3)));
    CHECK(SUCCEEDED(CMD(DrawPrimitive,D3DPT_TRIANGLELIST,1,1)));
    CHECK(SUCCEEDED(CMD(Present,NULL,NULL,NULL,NULL)));
    CHECK(map[1]==292 && f[25]==3 && f[41]==3 && !(f[42]&256));
    data[1].x=11.f;
    CHECK(!memcmp(f+61,data+1,3*stride));
    map[0]=0;
    // Sparse draws are cheaper as a triangle list than a separate index block.
    CHECK(SUCCEEDED(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,-6,7,4,4,1)));
    CHECK(SUCCEEDED(CMD(Present,NULL,NULL,NULL,NULL)));
    CHECK(map[1]==148 && !(f[6]&256) && !memcmp(f+25,data+1,stride) && !memcmp(f+29,data+3,2*stride));
    map[0]=0;
    CHECK(SUCCEEDED(CMD(DrawPrimitiveUP,D3DPT_TRIANGLELIST,1,data,stride)));
    CHECK(SUCCEEDED(CMD(GetStreamSource,0,&vCopy,&off,&pitch)) && !vCopy);
    CHECK(SUCCEEDED(CMD(GetIndices,&ibCopy)) && ibCopy==ib && IB_FREE(ibCopy)==2);
    CHECK(SUCCEEDED(CMD(SetStreamSource,0,v,offset,stride)));
    CHECK(SUCCEEDED(CMD(DrawIndexedPrimitiveUP,D3DPT_TRIANGLELIST,0,4,2,local,D3DFMT_INDEX16,data,stride)));
    expectUnbound();
    CHECK(SUCCEEDED(CMD(Present,NULL,NULL,NULL,NULL)));
    map[0]=0;
    CHECK(SUCCEEDED(CMD(SetStreamSource,0,v,offset,stride)));
    CHECK(SUCCEEDED(CMD(SetIndices,ib)));
    CHECK(VB_FREE(v)==1 && IB_FREE(ib)==1);
    CHECK(SUCCEEDED(CMD(Reset,params)));
    expectUnbound();
    limits();
}
