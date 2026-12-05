package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.VenueListQueryDTO;
import com.classfit.entity.Venue;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.VenueMapper;
import com.classfit.result.PageResult;
import com.classfit.service.PortalVenueService;
import com.classfit.utils.PageUtil;
import com.classfit.vo.VenueDetailVO;
import com.classfit.vo.VenueListVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PortalVenueServiceImpl implements PortalVenueService {

    private static final double EARTH_RADIUS_KM = 6371.0;

    private final VenueMapper venueMapper;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public PageResult<VenueListVO> page(VenueListQueryDTO dto) {
        if (dto.getLongitude() != null || dto.getLatitude() != null) {
            if (dto.getLongitude() == null || dto.getLatitude() == null
                    || dto.getLongitude().abs().compareTo(BigDecimal.valueOf(180)) > 0
                    || dto.getLatitude().abs().compareTo(BigDecimal.valueOf(90)) > 0) {
                throw new BusinessException(1003, "坐标参数不合法");
            }
        }
        Page<VenueListVO> page = new Page<>(dto.getPage(), dto.getPageSize());
        IPage<VenueListVO> result = venueMapper.selectVenueList(page, dto);
        return PageUtil.toPageResult(result);
    }

    @Override
    public VenueDetailVO detail(Long id, BigDecimal longitude, BigDecimal latitude) {
        Venue venue = venueMapper.selectById(id);
        if (venue == null || venue.getStatus() == null || venue.getStatus() == 0) {
            throw new BusinessException(1003, "场馆不存在");
        }
        VenueDetailVO vo = new VenueDetailVO();
        BeanUtils.copyProperties(venue, vo);
        vo.setId(String.valueOf(venue.getId()));
        vo.setDistanceKm(calcDistance(longitude, latitude, venue.getLongitude(), venue.getLatitude()));
        vo.setCourses(queryCourses(venue.getId()));
        vo.setCoaches(queryCoaches(venue.getId()));
        return vo;
    }

    private List<VenueDetailVO.CourseBrief> queryCourses(Long venueId) {
        return jdbcTemplate.query(
                "SELECT DISTINCT c.id, c.name, c.type, c.duration_minutes, c.avg_rating " +
                        "FROM course_schedule cs JOIN course c ON cs.course_id = c.id " +
                        "WHERE cs.venue_id = ? AND cs.deleted = 0 AND cs.start_time > NOW() " +
                        "AND c.deleted = 0 AND c.status = 1 AND c.audit_status = 2 " +
                        "ORDER BY c.id LIMIT 10",
                ps -> ps.setLong(1, venueId),
                (rs, i) -> {
                    VenueDetailVO.CourseBrief brief = new VenueDetailVO.CourseBrief();
                    brief.setId(String.valueOf(rs.getLong("id")));
                    brief.setName(rs.getString("name"));
                    brief.setType(rs.getInt("type"));
                    brief.setDurationMinutes(rs.getInt("duration_minutes"));
                    brief.setAvgRating(rs.getBigDecimal("avg_rating"));
                    return brief;
                });
    }

    private List<VenueDetailVO.CoachBrief> queryCoaches(Long venueId) {
        return jdbcTemplate.query(
                "SELECT DISTINCT co.id, co.real_name, co.specialties, co.rating " +
                        "FROM course_schedule cs JOIN coach co ON cs.coach_id = co.id " +
                        "WHERE cs.venue_id = ? AND cs.deleted = 0 AND cs.start_time > NOW() " +
                        "AND co.deleted = 0 AND co.status = 1 " +
                        "ORDER BY co.id LIMIT 10",
                ps -> ps.setLong(1, venueId),
                (rs, i) -> {
                    VenueDetailVO.CoachBrief brief = new VenueDetailVO.CoachBrief();
                    brief.setId(String.valueOf(rs.getLong("id")));
                    brief.setRealName(rs.getString("real_name"));
                    brief.setSpecialties(rs.getString("specialties"));
                    brief.setRating(rs.getBigDecimal("rating"));
                    return brief;
                });
    }

    private BigDecimal calcDistance(BigDecimal lon1, BigDecimal lat1, BigDecimal lon2, BigDecimal lat2) {
        if (lon1 == null || lat1 == null || lon2 == null || lat2 == null) {
            return null;
        }
        double dLat = Math.toRadians(lat2.doubleValue() - lat1.doubleValue());
        double dLon = Math.toRadians(lon2.doubleValue() - lon1.doubleValue());
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1.doubleValue())) * Math.cos(Math.toRadians(lat2.doubleValue()))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double distance = EARTH_RADIUS_KM * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return BigDecimal.valueOf(distance).setScale(1, RoundingMode.HALF_UP);
    }
}
