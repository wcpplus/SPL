package org.farm2.files.service.impl;

import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.files.dao.ResourceFileDao;
import org.farm2.files.dao.ResourceFileRegisteDao;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ResourceFileServiceImpl 缓存口径单测（N1 修复）。
 *
 * 背景：delResourceFile/submit/cancel/edit 四个写路径原来改库不驱逐 RESOURCE_FILE 缓存，
 * isByCache=true 的读取方（下载/预览/文档转换/AI 切片等约 20 处）会拿到已删/旧态"幽灵"对象。
 * 本类用 Mockito 隔离 DAO，缓存走 FarmCaches 真实单例（同 FlowBiztypeServiceImplTest 范式），
 * 断言每个写路径成功后对应缓存键被撕，下次读取强制回库。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class ResourceFileServiceImplTest {

    private static final String FILE_ID = "fid-n1-0001";
    private static final String VIEW_ID = "fid-n1-view";
    private static final String APP_ID = "app-n1-0001";

    @Mock
    private ResourceFileDao resourceFileDao;
    @Mock
    private ResourceFileRegisteDao resourceFileRegisteDao;
    @Mock
    private FarmParameterInter farmParameter;
    @InjectMocks
    private ResourceFileServiceImpl service;

    @BeforeEach
    void clearCache() {
        //真实缓存单例跨用例共享，每用例前清键防串数据
        FarmCaches.getInstance().removeCacheData(FILE_ID, FarmCacheKeys.RESOURCE_FILE);
        FarmCaches.getInstance().removeCacheData(VIEW_ID, FarmCacheKeys.RESOURCE_FILE);
    }

    private ResourceFile file(String id, String state) {
        ResourceFile f = new ResourceFile();
        f.setId(id);
        f.setState(state);
        f.setResourcekey("DEFAULT");
        f.setRelativepath("2026/11/10");
        f.setFilename(id + ".farm.file");
        return f;
    }

    /** getFilePath 依赖系统参数配置文件根目录；相对路径不存在也不影响本类断言（delete/length 均不抛） */
    private void stubFileDir() {
        when(farmParameter.getStringListParameter("farm2.config.file.dir"))
                .thenReturn(List.of("DEFAULT:target/farm2-n1-testdir"));
    }

    private void seedGhostCache(String id) {
        ResourceFile ghost = file(id, "1");
        ghost.setTitle("幽灵缓存对象");
        FarmCaches.getInstance().putCacheData(id, ghost, FarmCacheKeys.RESOURCE_FILE);
        assertTrue(FarmCaches.getInstance().isCacheData(id, FarmCacheKeys.RESOURCE_FILE));
    }

    //---------------- delResourceFile ----------------

    @Test
    void delResourceFile_evictsGhostCache_whenTempRowDeleted() {
        seedGhostCache(FILE_ID);
        when(resourceFileDao.findById(FILE_ID)).thenReturn(file(FILE_ID, "0"));
        stubFileDir();

        service.delResourceFile(FILE_ID);

        verify(resourceFileDao).deleteById(FILE_ID);
        assertFalse(FarmCaches.getInstance().isCacheData(FILE_ID, FarmCacheKeys.RESOURCE_FILE),
                "临时文件物理删除后缓存必须同步驱逐");
    }

    @Test
    void delResourceFile_persistentFile_notDeletedAndCacheKept() {
        seedGhostCache(FILE_ID);
        when(resourceFileDao.findById(FILE_ID)).thenReturn(file(FILE_ID, "1"));

        service.delResourceFile(FILE_ID);

        verify(resourceFileDao, never()).deleteById(any());
        assertTrue(FarmCaches.getInstance().isCacheData(FILE_ID, FarmCacheKeys.RESOURCE_FILE),
                "持久附件不允许删除，缓存也不应被动");
    }

    //---------------- submit ----------------

    @Test
    void submit_flipsStateAndEvictsCache() {
        seedGhostCache(FILE_ID);
        ResourceFile rfile = file(FILE_ID, "0");
        when(resourceFileDao.findById(FILE_ID)).thenReturn(rfile);
        stubFileDir();

        service.submit(FILE_ID, Farm2RegisteTypeEnum.PERF_SCORE, APP_ID);

        assertEquals("1", rfile.getState());
        verify(resourceFileDao).update(rfile);
        assertFalse(FarmCaches.getInstance().isCacheData(FILE_ID, FarmCacheKeys.RESOURCE_FILE),
                "临时→持久翻转后旧 STATE=0 缓存必须驱逐");
    }

    @Test
    void submit_alreadyPersistent_keepsCacheWithoutUpdate() {
        seedGhostCache(FILE_ID);
        ResourceFile rfile = file(FILE_ID, "1");
        when(resourceFileDao.findById(FILE_ID)).thenReturn(rfile);
        stubFileDir();

        service.submit(FILE_ID, Farm2RegisteTypeEnum.PERF_SCORE, APP_ID);

        verify(resourceFileDao, never()).update(any());
        assertTrue(FarmCaches.getInstance().isCacheData(FILE_ID, FarmCacheKeys.RESOURCE_FILE),
                "已是持久态无库行变化，不做无谓驱逐");
    }

    //---------------- cancel ----------------

    @Test
    void cancel_flipsBackToTempAndEvictsCache() {
        seedGhostCache(FILE_ID);
        ResourceFile rfile = file(FILE_ID, "1");
        when(resourceFileRegisteDao.countData(anyList())).thenReturn(0);
        when(resourceFileDao.findById(FILE_ID)).thenReturn(rfile);

        service.cancel(FILE_ID, Farm2RegisteTypeEnum.PERF_SCORE, APP_ID);

        assertEquals("0", rfile.getState());
        verify(resourceFileDao).update(rfile);
        assertFalse(FarmCaches.getInstance().isCacheData(FILE_ID, FarmCacheKeys.RESOURCE_FILE),
                "持久→临时翻转后旧 STATE=1 缓存必须驱逐");
    }

    @Test
    void cancel_recursivelyEvictsViewFileCache() {
        seedGhostCache(FILE_ID);
        seedGhostCache(VIEW_ID);
        ResourceFile main = file(FILE_ID, "1");
        main.setVfileid(VIEW_ID);
        ResourceFile view = file(VIEW_ID, "1");
        when(resourceFileRegisteDao.countData(anyList())).thenReturn(0);
        when(resourceFileDao.findById(FILE_ID)).thenReturn(main);
        when(resourceFileDao.findById(VIEW_ID)).thenReturn(view);

        service.cancel(FILE_ID, Farm2RegisteTypeEnum.PERF_SCORE, APP_ID);

        verify(resourceFileDao).update(main);
        verify(resourceFileDao).update(view);
        assertFalse(FarmCaches.getInstance().isCacheData(FILE_ID, FarmCacheKeys.RESOURCE_FILE));
        assertFalse(FarmCaches.getInstance().isCacheData(VIEW_ID, FarmCacheKeys.RESOURCE_FILE),
                "递归注销的预览替身缓存必须由内层调用按自身 ID 驱逐");
    }

    @Test
    void cancel_healsGhostCacheWhenRowMissing() {
        seedGhostCache(FILE_ID);
        when(resourceFileRegisteDao.countData(anyList())).thenReturn(0);
        when(resourceFileDao.findById(FILE_ID)).thenReturn(null);

        service.cancel(FILE_ID, Farm2RegisteTypeEnum.PERF_SCORE, APP_ID);

        verify(resourceFileDao, never()).update(any());
        assertFalse(FarmCaches.getInstance().isCacheData(FILE_ID, FarmCacheKeys.RESOURCE_FILE),
                "库行已失但缓存残留=幽灵对象，cancel 须顺手治愈");
    }

    //---------------- editResourceFileEntity ----------------

    @Test
    void editResourceFileEntity_evictsCache() {
        ResourceFile existing = file(FILE_ID, "1");
        existing.setTitle("旧标题");
        when(resourceFileDao.findById(FILE_ID)).thenReturn(existing);
        ResourceFile incoming = file(FILE_ID, "1");
        incoming.setTitle("新标题");
        //edit 内部 getResourceFileById(id,false) 会把库对象回填进缓存，先证明它确实进了缓存
        seedGhostCache(FILE_ID);

        service.editResourceFileEntity(incoming);

        verify(resourceFileDao).update(any(ResourceFile.class));
        assertFalse(FarmCaches.getInstance().isCacheData(FILE_ID, FarmCacheKeys.RESOURCE_FILE),
                "通用编辑保存后缓存必须驱逐，后续读取回库拿新值");
    }
}
