package ng.ereach.facilityserver.iam.converters;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import ng.ereach.facilityserver.iam.entities.enums.MembershipStatus;

@Converter(autoApply = true)
public class MembershipStatusConverter implements AttributeConverter<MembershipStatus, String> {

    @Override
    public String convertToDatabaseColumn(MembershipStatus attribute) {
        return attribute == null ? null : attribute.getStatus();
    }

    @Override
    public MembershipStatus convertToEntityAttribute(String dbData) {
        return dbData == null ? null : MembershipStatus.fromStatus(dbData);
    }
}
