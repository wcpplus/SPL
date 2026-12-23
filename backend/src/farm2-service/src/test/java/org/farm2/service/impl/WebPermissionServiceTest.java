package org.farm2.service.impl;

import org.farm2.service.enums.FarmKnowPopEnum;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

class WebPermissionServiceTest {

    @Test
    void 附件预览或下载任一权限即可读附件() {
        WebPermissionService service = spy(new WebPermissionService());
        doReturn(Set.of(FarmKnowPopEnum.FILE_VIEW.name()))
                .when(service).getUserKnowPermissions("K_VIEW");
        doReturn(Set.of(FarmKnowPopEnum.FILE_DOWNLOAD.name()))
                .when(service).getUserKnowPermissions("K_DOWNLOAD");
        doReturn(Set.of(FarmKnowPopEnum.VIEW.name()))
                .when(service).getUserKnowPermissions("K_READ_ONLY");

        assertTrue(service.canReadAttachments("K_VIEW"));
        assertTrue(service.canReadAttachments("K_DOWNLOAD"));
        assertFalse(service.canReadAttachments("K_READ_ONLY"));
        assertFalse(service.canReadAttachments(" "));
    }
}
