import { describe, expect, it } from 'vitest';
import { photoMarkerContent, infoCardContent } from '../KakaoMapProvider';

describe('photo marker html', () => {
  it('embeds the shop photo as marker image', () => {
    const html = photoMarkerContent({
      id: 1, name: '가상테라피', lat: 1, lng: 2, address: 'a', phone: '0',
      dong_code: '1', dong_name: '동', photo: 'seed/shop-01.jpg',
    });
    expect(html).toContain('/photos/seed/shop-01.jpg');
    expect(html).toContain('photo-marker');
  });

  it('escapes shop name in title', () => {
    const html = photoMarkerContent({
      id: 1, name: '<b>x</b>', lat: 1, lng: 2, address: 'a', phone: '0',
      dong_code: '1', dong_name: '동', photo: 'seed/shop-01.jpg',
    });
    expect(html).not.toContain('<b>x</b>');
  });
});

describe('info card html', () => {
  it('shows shop name, dong, and phone', () => {
    const html = infoCardContent({
      id: 1, name: '가상테라피', lat: 1, lng: 2, address: 'a', phone: '0507-1',
      dong_code: '1', dong_name: '운정동', photo: null,
    });
    expect(html).toContain('가상테라피');
    expect(html).toContain('운정동');
    expect(html).toContain('0507-1');
    expect(html).toContain('info-card');
  });

  it('escapes injected markup in name', () => {
    const html = infoCardContent({
      id: 1, name: '<img src=x>', lat: 1, lng: 2, address: 'a', phone: '0',
      dong_code: '1', dong_name: '동', photo: null,
    });
    expect(html).not.toContain('<img src=x>');
  });
});
