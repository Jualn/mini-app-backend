package cn.jualn.miniapp.module.points.service.material;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.media.service.points.PointMaterialService;
import cn.jualn.miniapp.module.points.service.hours.ServiceHoursProposals;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The outer binding check protects the response even after the media owner has committed. */
class PointsMaterialIntakeTest {
    private final ServiceHoursProposals proposals = mock(ServiceHoursProposals.class);
    private final PointMaterialService media = mock(PointMaterialService.class);
    private final PointsMaterialIntake intake = new PointsMaterialIntake(proposals, media);

    @Test
    void rejectedOwnerCannotStartMediaEvenWithAnInvalidDeclarationList() {
        var denial = ContractProblemException.forbidden("owner rejected");
        when(proposals.materialBinding(41, true)).thenThrow(denial);
        assertSame(denial, assertThrows(ContractProblemException.class, () -> intake.upload(41, null, "key")));
        verifyNoInteractions(media);
    }

    @Test
    void credentialsCannotReachAChangedBinding() {
        var files = List.of(new PointMaterial.Declaration("proof.pdf", "PDF", "application/pdf", 128));
        var credentials = mock(PointMaterial.Credentials.class);
        when(proposals.materialBinding(41, true)).thenReturn("original", "replacement");
        when(media.uploadForBinding(41, files, "key", "original")).thenReturn(credentials);
        var failure = assertThrows(ContractProblemException.class, () -> intake.upload(41, files, "key"));
        assertEquals("/problems/forbidden", failure.getType());
        var order = inOrder(proposals, media);
        order.verify(proposals).materialBinding(41, true);
        order.verify(media).uploadForBinding(41, files, "key", "original");
        order.verify(proposals).materialBinding(41, true);
    }

    @Test
    void registrationReturnsTheOwnersReceiptOnlyIfTheBindingStillMatches() {
        var receipt = mock(PointMaterial.File.class);
        when(proposals.materialBinding(41, true)).thenReturn("original");
        when(media.registerForBinding(41, "upload", 2, "key", "original")).thenReturn(receipt);
        assertSame(receipt, intake.register(41, "upload", 2, "key"));
        when(proposals.materialBinding(41, true)).thenReturn("original", "replacement");
        var failure = assertThrows(ContractProblemException.class, () -> intake.register(41, "upload", 2, "key"));
        assertEquals("/problems/forbidden", failure.getType());
        verify(media, times(2)).registerForBinding(41, "upload", 2, "key", "original");
    }
}
