package com.horsetrack.equinecare.modules.auth.service;

import com.horsetrack.equinecare.modules.auth.dto.StaffCreateRequestDTO;
import com.horsetrack.equinecare.modules.auth.entity.*;
import com.horsetrack.equinecare.modules.auth.repository.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class StaffOptionalProfileTest {
 @Test void employeesCanBeCreatedWithoutCertificateOrWorkplace() {
  var users=mock(UserRepository.class);
  var trainers=mock(TrainerProfileRepository.class);
  var vets=mock(VeterinarianProfileRepository.class);
  var staff=mock(StaffAccountService.class);
  when(users.save(any())).thenAnswer(i -> {User u=i.getArgument(0); u.setUserId(1); return u;});
  var service=new AuthServiceImpl(users, mock(org.springframework.security.crypto.password.PasswordEncoder.class),
    mock(HorseOwnerProfileRepository.class),trainers,vets,mock(GroomProfileRepository.class),
    mock(com.horsetrack.equinecare.modules.horse.repository.StallRepository.class),null,null,null,null,null,null,
    mock(com.horsetrack.equinecare.modules.audit.service.AuditTrail.class),null,staff);
  for(String role:List.of("Trainer","Veterinarian","Warehouse Manager")) {
   var request=StaffCreateRequestDTO.builder().username("employee").password("Password123")
    .email("employee@example.com").fullName("Employee Name").roleName(role).licenseNumber("  ").build();
   assertThat(service.createStaff(request).user().getRoleName()).isEqualTo(role);
  }
  var trainer=org.mockito.ArgumentCaptor.forClass(TrainerProfile.class);
  verify(trainers).save(trainer.capture());
  assertThat(trainer.getValue().getLicenseNumber()).isEqualTo("N/A");
  var vet=org.mockito.ArgumentCaptor.forClass(VeterinarianProfile.class);
  verify(vets).save(vet.capture());
  assertThat(vet.getValue().getVetLicenseNo()).isEqualTo("N/A");
  assertThat(vet.getValue().getClinicAffiliation()).isNull();
 }
}
