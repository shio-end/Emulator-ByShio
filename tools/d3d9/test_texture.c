// Windows integration test for the actual D3D9 adapter. Run in a private directory.
#define COBJMACROS
#include <windows.h>
#include <d3d9.h>
#include <stdio.h>
#include <string.h>

#define CHECK(expr) do { if(!(expr)) { fprintf(stderr,"FAIL at line %d: %s\n",__LINE__,#expr); ExitProcess(1); } } while(0)
#define CMD(f,...) IDirect3DDevice9_##f(dev,__VA_ARGS__)
#define NEW(w,h,fmt,out) CMD(CreateTexture,w,h,1,0,fmt,D3DPOOL_MANAGED,out,NULL)
typedef struct { float x,y,z; DWORD color; float u,v; } Vertex;
static IDirect3DDevice9 *dev;
static DWORD *map;

static void draw(BOOL changed, DWORD rgba) {
    Vertex v[]={{0,0,0,0xffffffff,0,0},{1,0,0,0xffffffff,1,0},{0,1,0,0xffffffff,0,1}};
    DWORD ix[]={0,1,2};
    CHECK(SUCCEEDED(CMD(SetFVF,D3DFVF_XYZ|D3DFVF_DIFFUSE|D3DFVF_TEX1)));
    CHECK(SUCCEEDED(CMD(DrawIndexedPrimitiveUP,D3DPT_TRIANGLELIST,0,3,1,ix,D3DFMT_INDEX32,v,sizeof(Vertex))));
    CHECK(SUCCEEDED(CMD(Present,NULL,NULL,NULL,NULL)));
    DWORD *frame=map+4;
    CHECK(map[0]==1 && frame[0]==0x39474853 && frame[4]==1);
    CHECK(map[1]==20+80+(changed?24:0)+sizeof(v));
    CHECK(frame[8]==(changed?33:1));
    if(changed) {
        CHECK(frame[25]==2 && frame[26]==2 && frame[30]==rgba);
    }
    CHECK(!memcmp(frame+(changed?31:25),v,sizeof(v)));
    map[0]=0;
}

#include "test_buffers.h"

int main(void) {
    WCHAR temp[MAX_PATH],path[MAX_PATH];
    CHECK(GetTempPathW(MAX_PATH,temp) && GetTempFileNameW(temp,L"sho",0,path));
    HANDLE file=CreateFileW(path,GENERIC_READ|GENERIC_WRITE,FILE_SHARE_READ|FILE_SHARE_WRITE,
        NULL,OPEN_EXISTING,0,NULL);
    CHECK(file!=INVALID_HANDLE_VALUE);
    HANDLE mem=CreateFileMappingW(file,NULL,PAGE_READWRITE,0,1048576+16,NULL);
    CHECK(mem);
    map=MapViewOfFile(mem,FILE_MAP_ALL_ACCESS,0,0,0);
    CHECK(map && SetEnvironmentVariableW(L"SHIO_D3D9_MAP",path));
    IDirect3D9 *api=Direct3DCreate9(D3D_SDK_VERSION);
    CHECK(api);
    D3DPRESENT_PARAMETERS p={0};
    p.Windowed=TRUE; p.BackBufferWidth=800; p.BackBufferHeight=480;
    CHECK(SUCCEEDED(IDirect3D9_CreateDevice(api,0,D3DDEVTYPE_HAL,NULL,0,&p,&dev)));
    IDirect3DTexture9 *tex[17];
    CHECK(FAILED(NEW(257,1,D3DFMT_A8R8G8B8,tex)));
    CHECK(FAILED(NEW(1,0,D3DFMT_A8R8G8B8,tex)));
    CHECK(FAILED(NEW(1,1,D3DFMT_DXT1,tex)));
    for(int i=0;i<16;i++) CHECK(SUCCEEDED(NEW(256,256,D3DFMT_X8R8G8B8,&tex[i])));
    CHECK(NEW(1,1,D3DFMT_A8R8G8B8,&tex[16])==D3DERR_OUTOFVIDEOMEMORY);
    for(int i=0;i<16;i++) CHECK(IDirect3DTexture9_Release(tex[i])==0);
    D3DFORMAT formats[]={D3DFMT_A8R8G8B8,D3DFMT_X8R8G8B8,D3DFMT_R5G6B5};
    DWORD source[]={0x78123456,0x00123456,0xf81f};
    DWORD result[]={0x78563412,0xff563412,0xffff00ff};
    for(int i=0;i<3;i++) {
        CHECK(SUCCEEDED(NEW(2,2,formats[i],tex)));
        D3DLOCKED_RECT l;
        RECT bad={0,0,3,1},rect={1,1,2,2};
        CHECK(FAILED(IDirect3DTexture9_LockRect(*tex,0,&l,&bad,0)));
        CHECK(SUCCEEDED(IDirect3DTexture9_LockRect(*tex,0,&l,&rect,0)));
        CHECK(l.Pitch==(i==2?4:8));
        memcpy(l.pBits,&source[i],l.Pitch/2);
        CHECK(FAILED(IDirect3DTexture9_LockRect(*tex,0,&l,NULL,0)));
        CHECK(SUCCEEDED(IDirect3DTexture9_UnlockRect(*tex,0)));
        CHECK(SUCCEEDED(CMD(SetTexture,0,(IDirect3DBaseTexture9*)*tex)));
        draw(TRUE,result[i]);
        CHECK(SUCCEEDED(IDirect3DTexture9_LockRect(*tex,0,&l,NULL,D3DLOCK_READONLY)));
        CHECK(SUCCEEDED(IDirect3DTexture9_UnlockRect(*tex,0)));
        draw(FALSE,0);
        CHECK(SUCCEEDED(IDirect3DTexture9_LockRect(*tex,0,&l,&rect,0)));
        memset(l.pBits,255,l.Pitch/2);
        CHECK(SUCCEEDED(IDirect3DTexture9_UnlockRect(*tex,0)));
        draw(TRUE,0xffffffff);
        CHECK(IDirect3DTexture9_Release(*tex)==1);
        CHECK(SUCCEEDED(CMD(SetTexture,0,NULL)));
        CHECK(SUCCEEDED(CMD(Present,NULL,NULL,NULL,NULL)));
        CHECK(map[8]==0);
        map[0]=0;
    }
    bufferTest(2,&p); bufferTest(4,&p);
    puts("PASS: dynamic vertex and 16/32-bit index buffers, offsets, snapshots, bounds, reset and memory budget");
    IDirect3DDevice9_Release(dev);
    IDirect3D9_Release(api);
    UnmapViewOfFile(map);
    CloseHandle(mem); CloseHandle(file);
    DeleteFileW(path);
    puts("PASS: 16 slots, bounds, BGRA/XRGB/565, partial writes, read-only reuse, re-upload, release and 32-bit indexing");
    return 0;
}
