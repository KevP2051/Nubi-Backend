package com.numi.modules.user.mapper;

import com.numi.modules.user.dto.UserPreferencesResponse;
import com.numi.modules.user.dto.UserResponse;
import com.numi.modules.user.entity.User;
import com.numi.modules.user.entity.UserPreferences;
import org.mapstruct.Mapper;

@Mapper
public interface UserMapper {

    UserResponse toResponse(User user);

    UserPreferencesResponse toResponse(UserPreferences preferences);
}
