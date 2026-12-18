import type { Resource } from './api/resources'

interface Field {
  key: string
  label: string
  required?: boolean
  maxLength?: number
  kind?: 'number' | 'textarea' | 'gender'
  min?: number
  max?: number
  step?: string
}

export const resourceFields: Record<Resource, Field[]> = {
  venue: [
    { key: 'name', label: '场馆名称', required: true, maxLength: 100 },
    { key: 'city', label: '城市', required: true, maxLength: 20 },
    { key: 'district', label: '区县', maxLength: 30 },
    { key: 'address', label: '详细地址', required: true, maxLength: 255 },
    { key: 'longitude', label: '经度', required: true, kind: 'number', min: -180, max: 180, step: '0.000001' },
    { key: 'latitude', label: '纬度', required: true, kind: 'number', min: -90, max: 90, step: '0.000001' },
    { key: 'phone', label: '前台电话', maxLength: 20 },
    { key: 'businessHours', label: '营业时间', maxLength: 100 },
    { key: 'coverUrl', label: '封面图 URL', maxLength: 512 },
    { key: 'description', label: '场馆介绍', kind: 'textarea', maxLength: 1000 },
  ],
  coach: [
    { key: 'realName', label: '教练姓名', required: true, maxLength: 50 },
    { key: 'gender', label: '性别', kind: 'gender' },
    { key: 'avatarUrl', label: '头像 URL', maxLength: 512 },
    { key: 'specialties', label: '擅长项目', maxLength: 100 },
    { key: 'years', label: '从业年限', kind: 'number', min: 0, max: 50 },
    { key: 'intro', label: '个人简介', kind: 'textarea', maxLength: 1000 },
  ],
}

export const resourceLabels = {
  venue: { title: '场馆', active: '营业', inactive: '停业' },
  coach: { title: '教练', active: '在岗', inactive: '停用' },
}
