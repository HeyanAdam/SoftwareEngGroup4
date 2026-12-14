// @vitest-environment jsdom
import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import DigitalAvatar from '../components/DigitalAvatar.vue'

describe('DigitalAvatar 青春学生形象', () => {
  it('默认渲染校园学生 SVG、模式徽标和说话状态', async () => {
    const wrapper = mount(DigitalAvatar, {
      props: { mode: 'gentle', state: 'speaking', size: 'lg' },
    })
    expect(wrapper.classes()).toContain('digital-avatar--gentle')
    expect(wrapper.find('.student-avatar').exists()).toBe(true)
    expect(wrapper.find('.student-avatar').classes()).toContain('student-avatar--speaking')
    expect(wrapper.find('.student-avatar__svg').exists()).toBe(true)
    expect(wrapper.text()).toContain('温柔模式')
    expect(wrapper.find('.digital-avatar__aura').exists()).toBe(true)

    await wrapper.setProps({ mode: 'scholar', state: 'listening' })
    expect(wrapper.classes()).toContain('digital-avatar--scholar')
    expect(wrapper.find('.student-avatar').classes()).toContain('student-avatar--listening')
    expect(wrapper.text()).toContain('学霸模式')
  })

  it('桌宠小尺寸隐藏文字徽标但保留学生形象', () => {
    const wrapper = mount(DigitalAvatar, {
      props: { mode: 'strict', state: 'idle', size: 'sm' },
    })
    expect(wrapper.find('.student-avatar').exists()).toBe(true)
    expect(wrapper.find('.digital-avatar__mode-badge').exists()).toBe(false)
  })
})
