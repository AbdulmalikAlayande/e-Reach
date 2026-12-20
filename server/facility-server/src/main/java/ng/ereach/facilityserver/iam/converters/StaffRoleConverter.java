package ng.ereach.facilityserver.iam.converters;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import ng.ereach.facilityserver.iam.entities.enums.StaffRole;

@Converter(autoApply = true)
public class StaffRoleConverter implements AttributeConverter<StaffRole, String> {

    @Override
    public String convertToDatabaseColumn(StaffRole attribute) {
        return attribute == null ? null : attribute.getCode();
    }

    @Override
    public StaffRole convertToEntityAttribute(String dbData) {
        return dbData == null ? null : StaffRole.fromCode(dbData);
    }
}
