import orchard from './pitaya-orchard.webp'
import flower from './pitaya-flower.webp'
import fruit from './pitaya-fruit.webp'

export const photos = {
  orchard: {
    src: orchard, alt: '火龙果植株沿水泥支柱成行种植',
    author: 'VinetVas17', source: 'https://commons.wikimedia.org/wiki/File:Dragon_fruit_Plantation.jpg',
    license: 'CC BY-SA 4.0', licenseUrl: 'https://creativecommons.org/licenses/by-sa/4.0/',
  },
  flower: {
    src: flower, alt: '开放的白色火龙果花及淡黄色花蕊',
    author: 'Paul venter', source: 'https://commons.wikimedia.org/wiki/File:Hylocereus_undatus00.jpg',
    license: 'CC BY-SA 3.0', licenseUrl: 'https://creativecommons.org/licenses/by-sa/3.0/',
  },
  fruit: {
    src: fruit, alt: '手中托着带有粉红果皮和绿色鳞片的火龙果',
    author: 'Gaurav Dhwaj Khadka', source: 'https://commons.wikimedia.org/wiki/File:Fruit_of_Hylocereus_undatus.jpg',
    license: 'CC BY 4.0', licenseUrl: 'https://creativecommons.org/licenses/by/4.0/',
  },
}

const samples = {
  'red-flesh.jpg': {
    alt: '红心火龙果切开后可见红色果肉和黑色种子',
    author: 'Fumikas Sagisavas', source: 'https://commons.wikimedia.org/wiki/File:Red_pitaya_pulp.jpg',
    license: 'CC0 1.0', licenseUrl: 'https://creativecommons.org/publicdomain/zero/1.0/',
  },
  'white-flesh.jpg': {
    alt: '红皮白心火龙果的整果及切面',
    author: 'SMasters', source: 'https://commons.wikimedia.org/wiki/File:Pitaya_cross_section_ed2.jpg',
    license: 'CC BY-SA 3.0', licenseUrl: 'https://creativecommons.org/licenses/by-sa/3.0/',
  },
  'yellow-pitaya.jpg': {
    alt: '黄皮火龙果的整果及白色果肉切面',
    author: 'Rhododendrites', source: 'https://commons.wikimedia.org/wiki/File:Yellow_dragon_fruit_(50831s).jpg',
    license: 'CC BY-SA 4.0', licenseUrl: 'https://creativecommons.org/licenses/by-sa/4.0/',
  },
}

export function varietyPhoto(path, cultivar) {
  const known = samples[path?.split('/').at(-1)]
  if (known) return known
  if (path !== 'assets/seed/测试图片.jpg') return null
  const key = { 白心火龙果: 'white-flesh.jpg', 黄皮火龙果: 'yellow-pitaya.jpg' }[cultivar]
  return samples[key || 'red-flesh.jpg']
}
